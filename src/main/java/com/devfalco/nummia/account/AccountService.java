package com.devfalco.nummia.account;

import com.devfalco.nummia.account.dto.AccountRequest;
import com.devfalco.nummia.account.dto.AccountResponse;
import com.devfalco.nummia.account.dto.CardSummary;
import com.devfalco.nummia.account.invoice.InvoicePeriod;
import com.devfalco.nummia.common.Money;
import com.devfalco.nummia.common.exception.ConflictException;
import com.devfalco.nummia.common.exception.NotFoundException;
import com.devfalco.nummia.billing.PlanService;
import com.devfalco.nummia.household.HouseholdPeople;
import com.devfalco.nummia.household.PersonFilter;
import com.devfalco.nummia.security.CurrentUser;
import com.devfalco.nummia.transaction.TransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AccountService {

    private static final LocalDate FAR_FUTURE = LocalDate.of(9999, 12, 31);

    private final AccountRepository repository;
    private final TransactionRepository transactions;
    private final PlanService plans;
    private final HouseholdPeople people;
    private final CurrentUser currentUser;

    @Transactional(readOnly = true)
    public List<AccountResponse> list(UUID userId, boolean includeArchived) {
        return list(userId, includeArchived, PersonFilter.ALL);
    }

    @Transactional(readOnly = true)
    public List<AccountResponse> list(UUID userId, boolean includeArchived, PersonFilter who) {
        List<FinancialAccount> accounts = includeArchived
                ? repository.findByUserIdOrderByNameAsc(userId)
                : repository.findByUserIdAndArchivedFalseOrderByNameAsc(userId);
        Map<UUID, BigDecimal> movements = movementsByAccount(userId, LocalDate.now());
        List<FinancialAccount> visible = accounts.stream().filter(a -> who.matches(a.getPersonId())).toList();
        CardTotals cards = cardTotals(userId, visible, LocalDate.now());
        return visible.stream()
                .map(a -> response(a, balance(a, movements), cards))
                .toList();
    }

    @Transactional(readOnly = true)
    public AccountResponse find(UUID userId, UUID id) {
        FinancialAccount a = get(userId, id);
        return response(a, balance(a, movementsByAccount(userId, LocalDate.now())));
    }

    @Transactional(readOnly = true)
    public BigDecimal balanceAt(FinancialAccount a, LocalDate until) {
        return balance(a, movementsByAccount(a.getUserId(), until));
    }

    /** @param cards negativo = o que se deve nos cartões; nulo = não há cartão */
    public record TotalBalance(BigDecimal accounts, BigDecimal cards) {
        public BigDecimal total() {
            return cards == null ? accounts : accounts.add(cards);
        }
    }

    /** Saldo consolidado das contas ativas (da pessoa filtrada) na data informada, sem a corretora. */
    @Transactional(readOnly = true)
    public TotalBalance totalBalance(UUID userId, LocalDate until, PersonFilter who) {
        Map<UUID, BigDecimal> movements = movementsByAccount(userId, until);
        BigDecimal accounts = BigDecimal.ZERO, cards = null;
        for (FinancialAccount a : repository.findByUserIdAndArchivedFalseOrderByNameAsc(userId)) {
            if (!who.matches(a.getPersonId()) || a.getType() == AccountType.INVESTMENT) continue;
            BigDecimal balance = balance(a, movements);
            if (a.getType() != AccountType.CREDIT_CARD) accounts = accounts.add(balance);
            else cards = cards == null ? balance : cards.add(balance);
        }
        return new TotalBalance(Money.of(accounts), cards == null ? null : Money.of(cards));
    }

    @Transactional
    public AccountResponse create(UUID userId, AccountRequest req) {
        String name = req.name().trim();
        if (repository.existsByUserIdAndNameIgnoreCase(userId, name)) {
            throw new ConflictException("Já existe uma conta com este nome.");
        }
        if (!Boolean.TRUE.equals(req.archived())) {
            plans.checkCanAddAccount(userId);
        }
        FinancialAccount a = new FinancialAccount();
        a.setUserId(userId);
        UUID me = currentUser.idOrNull();
        a.setPersonId(people.resolve(userId, req.person(), null, me != null ? me : userId));
        apply(a, req, name);
        repository.save(a);
        return response(a, Money.of(a.getInitialBalance()));
    }

    @Transactional
    public AccountResponse update(UUID userId, UUID id, AccountRequest req) {
        FinancialAccount a = get(userId, id);
        String name = req.name().trim();
        if (repository.existsByUserIdAndNameIgnoreCaseAndIdNot(userId, name, id)) {
            throw new ConflictException("Já existe uma conta com este nome.");
        }
        if (a.isArchived() && Boolean.FALSE.equals(req.archived())) {
            plans.checkCanAddAccount(userId); // desarquivar conta como uma conta nova
        }
        apply(a, req, name);
        a.setPersonId(people.resolve(userId, req.person(), a.getPersonId(), a.getPersonId()));
        return response(a, balance(a, movementsByAccount(userId, LocalDate.now())));
    }

    @Transactional
    public void delete(UUID userId, UUID id) {
        FinancialAccount a = get(userId, id);
        if (transactions.existsByAccountIdOrDestinationAccountId(id, id)) {
            throw new ConflictException("Conta possui movimentações. Arquive-a em vez de excluir.");
        }
        repository.delete(a);
    }

    public FinancialAccount get(UUID userId, UUID id) {
        return repository.findByIdAndUserId(id, userId).orElseThrow(() -> NotFoundException.of("Conta"));
    }

    private AccountResponse response(FinancialAccount a, BigDecimal balance) {
        return response(a, balance,
                (id, from, to) -> transactions.invoiceTotal(a.getUserId(), id, from, to));
    }

    private AccountResponse response(FinancialAccount a, BigDecimal balance, CardTotals totals) {
        CardSummary card = a.getType() == AccountType.CREDIT_CARD
                ? cardSummary(a, balance, LocalDate.now(), totals) : null;
        return AccountResponse.from(a, balance, card);
    }

    /** Separa a dívida do cartão em fatura fechada e aberta e calcula o limite livre. */
    private static CardSummary cardSummary(FinancialAccount a, BigDecimal balance, LocalDate today, CardTotals totals) {
        InvoicePeriod open = InvoicePeriod.containing(today, a.getClosingDay(), a.getDueDay());
        InvoicePeriod closed = InvoicePeriod.of(open.month().minusMonths(1), a.getClosingDay(), a.getDueDay());
        BigDecimal debt = balance.negate();
        BigDecimal openTotal = totals.between(a.getId(), open.start(), open.end());
        BigDecimal openUntilToday = totals.between(a.getId(), open.start(), today);
        BigDecimal future = totals.between(a.getId(), today.plusDays(1), FAR_FUTURE);

        // O que sobra da dívida fora do período aberto: positivo = falta pagar; negativo = pago adiantado.
        BigDecimal closedDebt = debt.subtract(openUntilToday);
        if (closedDebt.signum() < 0 || openTotal.signum() < 0) {
            // Pagamento adiantado abate a fatura aberta; crédito na aberta abate a fechada.
            BigDecimal net = closedDebt.add(openTotal);
            boolean prepaid = closedDebt.signum() < 0;
            openTotal = prepaid ? net : BigDecimal.ZERO;
            closedDebt = prepaid ? BigDecimal.ZERO : net;
        }
        BigDecimal committed = debt.add(future).max(BigDecimal.ZERO);
        BigDecimal available = a.getCreditLimit() == null ? null
                : Money.of(a.getCreditLimit().subtract(committed).max(BigDecimal.ZERO));
        return new CardSummary(Money.of(openTotal.max(BigDecimal.ZERO)), open.dueDate(),
                Money.of(closedDebt.max(BigDecimal.ZERO)), closed.dueDate(), Money.of(committed), available);
    }

    /** Total das compras de um cartão entre duas datas, inclusive. */
    @FunctionalInterface
    private interface CardTotals {
        BigDecimal between(UUID accountId, LocalDate from, LocalDate to);
    }

    /** Busca de uma vez o que as faturas de todos os cartões da lista precisam. */
    private CardTotals cardTotals(UUID userId, List<FinancialAccount> accounts, LocalDate today) {
        LocalDate from = accounts.stream().filter(a -> a.getType() == AccountType.CREDIT_CARD)
                .map(a -> InvoicePeriod.containing(today, a.getClosingDay(), a.getDueDay()).start())
                .min(LocalDate::compareTo).orElse(null);
        if (from == null) return (id, start, end) -> BigDecimal.ZERO;
        Map<UUID, Map<LocalDate, BigDecimal>> days = new HashMap<>();
        for (Object[] row : transactions.cardTotalsByDay(userId, from)) {
            days.computeIfAbsent((UUID) row[0], k -> new HashMap<>()).put((LocalDate) row[1], (BigDecimal) row[2]);
        }
        return (id, start, end) -> days.getOrDefault(id, Map.of()).entrySet().stream()
                .filter(d -> !d.getKey().isBefore(start) && !d.getKey().isAfter(end))
                .map(Map.Entry::getValue).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private Map<UUID, BigDecimal> movementsByAccount(UUID userId, LocalDate until) {
        Map<UUID, BigDecimal> result = new HashMap<>();
        for (Object[] row : transactions.signedTotalsByAccount(userId, until)) {
            result.merge((UUID) row[0], (BigDecimal) row[1], BigDecimal::add);
        }
        for (Object[] row : transactions.incomingTransfersByAccount(userId, until)) {
            result.merge((UUID) row[0], (BigDecimal) row[1], BigDecimal::add);
        }
        return result;
    }

    private static BigDecimal balance(FinancialAccount a, Map<UUID, BigDecimal> movements) {
        return Money.of(a.getInitialBalance().add(movements.getOrDefault(a.getId(), BigDecimal.ZERO)));
    }

    private void apply(FinancialAccount a, AccountRequest req, String name) {
        a.setName(name);
        a.setType(req.type());
        a.setInstitution(req.institution());
        a.setInitialBalance(Money.of(req.initialBalance()));
        a.setCreditLimit(req.creditLimit());
        a.setColor(req.color());
        if (req.archived() != null) a.setArchived(req.archived());
        boolean card = req.type() == AccountType.CREDIT_CARD;
        a.setClosingDay(card ? req.closingDay() : null);
        a.setDueDay(card ? req.dueDay() : null);
    }
}
