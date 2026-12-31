package com.devfalco.nummia.transaction.importer;

import com.devfalco.nummia.account.AccountRepository;
import com.devfalco.nummia.account.AccountService;
import com.devfalco.nummia.account.AccountType;
import com.devfalco.nummia.account.FinancialAccount;
import com.devfalco.nummia.billing.PlanService;
import com.devfalco.nummia.category.Category;
import com.devfalco.nummia.category.CategoryRepository;
import com.devfalco.nummia.category.CategoryType;
import com.devfalco.nummia.common.Money;
import com.devfalco.nummia.common.exception.BusinessException;
import com.devfalco.nummia.household.HouseholdPeople;
import com.devfalco.nummia.transaction.OwnMoneyService;
import com.devfalco.nummia.transaction.Transaction;
import com.devfalco.nummia.transaction.TransactionRepository;
import com.devfalco.nummia.transaction.TransactionService;
import com.devfalco.nummia.transaction.TransactionType;
import com.devfalco.nummia.transaction.dto.TransactionRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Importação de extrato bancário: lê o arquivo, sugere categorias e grava o que o usuário confirmar. */
@Service
@RequiredArgsConstructor
public class StatementImportService {

    /** Tamanho máximo do arquivo de extrato. */
    public static final int MAX_FILE_BYTES = 2 * 1024 * 1024;

    private static final int HISTORY_SIZE = 2000;

    /** O pagamento da fatura pode cair no cartão alguns dias depois de sair do banco. */
    private static final int PAYMENT_DAYS = 5;

    private final AccountService accounts;
    private final AccountRepository accountRepository;
    private final CategoryRepository categories;
    private final TransactionRepository transactions;
    private final TransactionService transactionService;
    private final PlanService plans;
    private final HouseholdPeople people;
    private final OwnMoneyService ownMoney;
    private final com.devfalco.nummia.investment.InvestmentService investments;

    @Transactional(readOnly = true)
    public ImportPreviewResponse preview(UUID userId, UUID accountId, byte[] file) {
        FinancialAccount account = accounts.get(userId, accountId);
        plans.checkCanImport(userId);
        if (file == null || file.length == 0) {
            throw new BusinessException("Envie o arquivo do extrato.");
        }
        if (file.length > MAX_FILE_BYTES) {
            throw new BusinessException("O arquivo passa de 2 MB. Exporte um período menor.");
        }
        StatementParser.Result parsed = StatementParser.parse(file);

        CategorySuggester suggester = suggesterFor(userId);
        DuplicateIndex duplicates = duplicates(userId, accountId, parsed.rows());
        LocalDate today = LocalDate.now();
        InvestmentMovementDetector investmentMoves = new InvestmentMovementDetector(account);
        OwnMoneyDetector own = ownMoney.detectorFor(account.getPersonId() != null ? account.getPersonId() : userId);
        CardPaymentDetector payments = new CardPaymentDetector(account,
                accountRepository.findByUserIdAndArchivedFalseOrderByNameAsc(userId),
                transactions.findTransfers(userId, accountId, today.minusYears(1), today));

        List<ImportPreviewResponse.Item> items = parsed.rows().stream()
                .sorted(Comparator.comparing(StatementParser.Row::date).reversed())
                .map(row -> {
                    TransactionType type = row.amount().signum() > 0 ? TransactionType.INCOME : TransactionType.EXPENSE;
                    BigDecimal amount = Money.of(row.amount().abs());
                    CategoryType categoryType = type == TransactionType.INCOME ? CategoryType.INCOME : CategoryType.EXPENSE;
                    boolean payment = payments.isPayment(row);
                    boolean duplicate = duplicates.take(row.date(), type, amount)
                            || duplicates.takeTransfer(row.date(), type, amount, payment ? PAYMENT_DAYS : 0);
                    return new ImportPreviewResponse.Item(row.date(), row.description(), amount, type,
                            suggester.suggest(categoryType, row.description()), duplicate,
                            payment, payment ? payments.counterpart(row) : null,
                            payment ? null : investmentMoves.investmentName(row),
                            !payment && account.getType() != AccountType.CREDIT_CARD
                                    && own.detect(row.description(), row.amount().signum() < 0) != null);
                })
                .toList();
        return new ImportPreviewResponse(parsed.format().name(), items, parsed.skipped());
    }

    @Transactional
    public ImportResult importAll(UUID userId, ImportRequest request) {
        FinancialAccount account = accounts.get(userId, request.accountId());
        List<ImportRequest.Item> entries = request.items().stream().filter(i -> !i.onlyInvestment()).toList();
        // Só atualizar investimentos (aplicações já importadas) não gasta a cota de importações.
        if (!entries.isEmpty()) {
            plans.consumeImport(userId);
        }
        Map<String, BigDecimal> investmentMoves = new LinkedHashMap<>();
        for (ImportRequest.Item i : request.items()) {
            if (i.investmentName() == null || i.investmentName().isBlank() || i.transferAccountId() != null) continue;
            BigDecimal delta = i.type() == TransactionType.INCOME ? i.amount().negate() : i.amount();
            investmentMoves.merge(i.investmentName().trim(), delta, BigDecimal::add);
        }
        investments.applyStatementMovements(userId, investmentMoves);
        List<TransactionRequest> requests = entries.stream()
                .map(i -> {
                    if (i.type() == TransactionType.TRANSFER) {
                        throw new BusinessException("Para importar uma transferência, informe a outra conta.");
                    }
                    if (i.transferAccountId() != null) {
                        boolean in = i.type() == TransactionType.INCOME;
                        return new TransactionRequest(TransactionType.TRANSFER, i.amount(), i.description(), i.date(),
                                in ? i.transferAccountId() : request.accountId(),
                                in ? request.accountId() : i.transferAccountId(), null, null, false, null, null, null);
                    }
                    return new TransactionRequest(i.type(), i.amount(), i.description(), i.date(),
                            request.accountId(), null, i.categoryId(), null, false, null, null, i.ownMoneyOrDefault());
                })
                .toList();
        String person = request.person() != null || account.getPersonId() == null ? request.person()
                : people.asRequest(userId, account.getPersonId());
        int created = requests.isEmpty() ? 0 : transactionService.createAll(userId, person, requests);
        return new ImportResult(created, request.items().size() - entries.size());
    }

    CategorySuggester suggesterFor(UUID userId) {
        return new CategorySuggester(activeCategories(userId), categoryHistory(userId));
    }

    private List<Category> activeCategories(UUID userId) {
        return categories.findByUserIdOrderByTypeAscNameAsc(userId).stream().filter(c -> !c.isArchived()).toList();
    }

    private Map<String, UUID> categoryHistory(UUID userId) {
        Map<String, UUID> history = new LinkedHashMap<>();
        for (Transaction t : transactions.findCategorized(userId, PageRequest.of(0, HISTORY_SIZE))) {
            if (t.getCategory().isArchived()) continue;
            history.putIfAbsent(CategorySuggester.historyKey(t.getCategory().getType(), t.getDescription()),
                    t.getCategory().getId());
        }
        return history;
    }

    private DuplicateIndex duplicates(UUID userId, UUID accountId, List<StatementParser.Row> rows) {
        LocalDate from = rows.stream().map(StatementParser.Row::date).min(LocalDate::compareTo).orElseThrow();
        LocalDate to = rows.stream().map(StatementParser.Row::date).max(LocalDate::compareTo).orElseThrow();
        DuplicateIndex index = new DuplicateIndex();
        transactions.findByAccountAndPeriod(userId, accountId, from, to)
                .forEach(t -> index.add(t.getDate(), t.getType(), Money.of(t.getAmount())));
        transactions.findTransfers(userId, accountId, from.minusDays(PAYMENT_DAYS), to.plusDays(PAYMENT_DAYS))
                .forEach(t -> index.addTransfer(t.getDate(), t.getAccount().getId().equals(accountId)
                        ? TransactionType.EXPENSE : TransactionType.INCOME, Money.of(t.getAmount())));
        return index;
    }

    /** Conta quantas movimentações já existem por data, tipo e valor; cada uma "absorve" um lançamento do arquivo. */
    private static final class DuplicateIndex {
        private record Transfer(LocalDate date, TransactionType direction, BigDecimal amount) {
        }

        private final Map<String, Integer> counts = new HashMap<>();
        private final List<Transfer> transfers = new ArrayList<>();

        private static String key(LocalDate date, TransactionType type, BigDecimal amount) {
            return date + "|" + type + "|" + amount.stripTrailingZeros().toPlainString();
        }

        void add(LocalDate date, TransactionType type, BigDecimal amount) {
            counts.merge(key(date, type, amount), 1, Integer::sum);
        }

        void addTransfer(LocalDate date, TransactionType direction, BigDecimal amount) {
            transfers.add(new Transfer(date, direction, amount));
        }

        /** Transferência já lançada (à mão ou pelo extrato da outra conta), com até {@code days} de diferença. */
        boolean takeTransfer(LocalDate date, TransactionType direction, BigDecimal amount, int days) {
            Transfer match = transfers.stream()
                    .filter(t -> t.direction() == direction && t.amount().compareTo(amount) == 0
                            && Math.abs(ChronoUnit.DAYS.between(t.date(), date)) <= days)
                    .min(Comparator.comparingLong(t -> Math.abs(ChronoUnit.DAYS.between(t.date(), date))))
                    .orElse(null);
            return match != null && transfers.remove(match);
        }

        boolean take(LocalDate date, TransactionType type, BigDecimal amount) {
            String key = key(date, type, amount);
            int left = counts.getOrDefault(key, 0);
            if (left == 0) return false;
            counts.put(key, left - 1);
            return true;
        }
    }
}
