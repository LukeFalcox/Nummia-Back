package com.devfalco.nummia.bill;

import com.devfalco.nummia.account.AccountService;
import com.devfalco.nummia.audit.AuditService;
import com.devfalco.nummia.bill.dto.BillListResponse;
import com.devfalco.nummia.bill.dto.BillRequest;
import com.devfalco.nummia.bill.dto.BillResponse;
import com.devfalco.nummia.bill.dto.BillSummary;
import com.devfalco.nummia.bill.dto.PayBillRequest;
import com.devfalco.nummia.category.Category;
import com.devfalco.nummia.category.CategoryService;
import com.devfalco.nummia.category.CategoryType;
import com.devfalco.nummia.common.Money;
import com.devfalco.nummia.common.exception.BusinessException;
import com.devfalco.nummia.common.exception.NotFoundException;
import com.devfalco.nummia.household.HouseholdPeople;
import com.devfalco.nummia.household.PersonFilter;
import com.devfalco.nummia.security.CurrentUser;
import com.devfalco.nummia.transaction.Recurrence;
import com.devfalco.nummia.transaction.TransactionRepository;
import com.devfalco.nummia.transaction.TransactionService;
import com.devfalco.nummia.transaction.TransactionType;
import com.devfalco.nummia.transaction.dto.TransactionRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Contas a pagar e a receber. Pagar cria a movimentação; desfazer o pagamento a exclui. */
@Service
@RequiredArgsConstructor
public class BillService {

    private final BillRepository repository;
    private final AccountService accounts;
    private final CategoryService categories;
    private final TransactionService transactionService;
    private final TransactionRepository transactions;
    private final AuditService audit;
    private final HouseholdPeople people;
    private final CurrentUser currentUser;

    /** Contas do período; com {@code includeOverdue}, também as pendentes vencidas antes dele. */
    @Transactional(readOnly = true)
    public BillListResponse list(UUID userId, LocalDate from, LocalDate to, boolean includeOverdue, PersonFilter who) {
        if (from.isAfter(to)) {
            throw new BusinessException("A data inicial deve ser anterior à data final.");
        }
        LocalDate today = LocalDate.now();
        List<BillResponse> list = repository.findForPeriod(userId, from, to, includeOverdue).stream()
                .filter(b -> who.matches(b.getPersonId()))
                .map(b -> BillResponse.from(b, today)).toList();
        return new BillListResponse(list, summarize(list));
    }

    @Transactional(readOnly = true)
    public BillResponse find(UUID userId, UUID id) {
        return BillResponse.from(get(userId, id), LocalDate.now());
    }

    @Transactional
    public BillResponse create(UUID userId, BillRequest req) {
        Bill b = new Bill();
        b.setUserId(userId);
        UUID me = currentUser.idOrNull();
        b.setPersonId(people.resolve(userId, req.person(), null, me != null ? me : userId));
        apply(userId, b, req);
        repository.save(b);
        audit.log(userId, "BILL_CREATED", "Bill", b.getId(), b.getType() + " " + b.getAmount());
        return BillResponse.from(b, LocalDate.now());
    }

    @Transactional
    public BillResponse update(UUID userId, UUID id, BillRequest req) {
        Bill b = get(userId, id);
        if (b.getPaidAt() != null) {
            throw new BusinessException("Desfaça o pagamento antes de editar esta conta.");
        }
        apply(userId, b, req);
        b.setPersonId(people.resolve(userId, req.person(), b.getPersonId(), b.getPersonId()));
        return BillResponse.from(b, LocalDate.now());
    }

    @Transactional
    public void delete(UUID userId, UUID id) {
        Bill b = get(userId, id);
        repository.delete(b);
        audit.log(userId, "BILL_DELETED", "Bill", id, b.getDescription());
    }

    /** Marca como paga (ou recebida) criando a movimentação; se for mensal, cria a do próximo mês. */
    @Transactional
    public BillResponse pay(UUID userId, UUID id, PayBillRequest req) {
        Bill b = get(userId, id);
        if (b.getPaidAt() != null) {
            throw new BusinessException("Esta conta já foi paga.");
        }
        if (b.getCategory() == null) {
            throw new BusinessException("Escolha uma categoria para esta conta antes de pagar.");
        }
        LocalDate date = req.date() != null ? req.date() : LocalDate.now();
        BigDecimal amount = req.amount() != null ? req.amount() : b.getAmount();
        var created = transactionService.create(userId, new TransactionRequest(b.getType(), amount, b.getDescription(),
                date, req.accountId(), null, b.getCategory().getId(), b.getNotes(), false, null,
                people.asRequest(userId, b.getPersonId()), null));
        b.setPaidAt(date);
        b.setTransactionId(created.id());
        b.setAccount(accounts.get(userId, req.accountId()));
        if (b.isMonthly()) {
            createNext(b);
        }
        audit.log(userId, "BILL_PAID", "Bill", b.getId(), b.getType() + " " + amount);
        return BillResponse.from(b, LocalDate.now());
    }

    /** Volta para pendente e exclui a movimentação criada no pagamento. */
    @Transactional
    public BillResponse unpay(UUID userId, UUID id) {
        Bill b = get(userId, id);
        if (b.getPaidAt() == null) {
            throw new BusinessException("Esta conta ainda não foi paga.");
        }
        if (b.getTransactionId() != null) {
            transactions.findByIdAndUserId(b.getTransactionId(), userId).ifPresent(transactions::delete);
        }
        b.setPaidAt(null);
        b.setTransactionId(null);
        audit.log(userId, "BILL_UNPAID", "Bill", b.getId(), b.getDescription());
        return BillResponse.from(b, LocalDate.now());
    }

    private void createNext(Bill paid) {
        int day = paid.getRecurrenceDay() != null ? paid.getRecurrenceDay() : paid.getDueDate().getDayOfMonth();
        LocalDate due = Recurrence.next(paid.getDueDate(), day);
        if (repository.existsByUserIdAndDescriptionAndDueDate(paid.getUserId(), paid.getDescription(), due)) {
            return; // pagou, desfez e pagou de novo: a próxima já existe
        }
        Bill next = new Bill();
        next.setUserId(paid.getUserId());
        next.setPersonId(paid.getPersonId());
        next.setType(paid.getType());
        next.setDescription(paid.getDescription());
        next.setAmount(paid.getAmount());
        next.setDueDate(due);
        next.setAccount(paid.getAccount());
        next.setCategory(paid.getCategory());
        next.setNotes(paid.getNotes());
        next.setMonthly(true);
        next.setRecurrenceDay(day);
        repository.save(next);
    }

    private Bill get(UUID userId, UUID id) {
        return repository.findByIdAndUserId(id, userId).orElseThrow(() -> NotFoundException.of("Conta a pagar"));
    }

    private void apply(UUID userId, Bill b, BillRequest req) {
        if (req.type() == TransactionType.TRANSFER) {
            throw new BusinessException("Contas a pagar e a receber são despesas ou receitas.");
        }
        Category category = categories.get(userId, req.categoryId());
        CategoryType expected = req.type() == TransactionType.INCOME ? CategoryType.INCOME : CategoryType.EXPENSE;
        if (category.getType() != expected) {
            throw new BusinessException("A categoria informada não corresponde ao tipo da conta.");
        }
        b.setType(req.type());
        b.setDescription(req.description().trim());
        b.setAmount(Money.of(req.amount()));
        b.setDueDate(req.dueDate());
        b.setCategory(category);
        b.setAccount(req.accountId() == null ? null : accounts.get(userId, req.accountId()));
        b.setNotes(req.notes());
        b.setMonthly(Boolean.TRUE.equals(req.monthly()));
        b.setRecurrenceDay(b.isMonthly() ? req.dueDate().getDayOfMonth() : null);
    }

    private static BillSummary summarize(List<BillResponse> list) {
        BigDecimal toPay = BigDecimal.ZERO, toReceive = BigDecimal.ZERO, paid = BigDecimal.ZERO,
                received = BigDecimal.ZERO, overdue = BigDecimal.ZERO;
        long overdueCount = 0;
        for (BillResponse b : list) {
            boolean expense = b.type() == TransactionType.EXPENSE;
            if ("PAID".equals(b.status())) {
                if (expense) paid = paid.add(b.amount());
                else received = received.add(b.amount());
                continue;
            }
            if (expense) toPay = toPay.add(b.amount());
            else toReceive = toReceive.add(b.amount());
            if ("OVERDUE".equals(b.status()) && expense) {
                overdue = overdue.add(b.amount());
                overdueCount++;
            }
        }
        return new BillSummary(Money.of(toPay), Money.of(toReceive), Money.of(paid), Money.of(received),
                Money.of(overdue), overdueCount);
    }
}
