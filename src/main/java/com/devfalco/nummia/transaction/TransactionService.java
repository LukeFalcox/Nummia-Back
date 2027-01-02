package com.devfalco.nummia.transaction;

import com.devfalco.nummia.account.AccountService;
import com.devfalco.nummia.account.FinancialAccount;
import com.devfalco.nummia.audit.AuditService;
import com.devfalco.nummia.category.Category;
import com.devfalco.nummia.category.CategoryService;
import com.devfalco.nummia.category.CategoryType;
import com.devfalco.nummia.common.Money;
import com.devfalco.nummia.common.exception.BusinessException;
import com.devfalco.nummia.common.exception.NotFoundException;
import com.devfalco.nummia.common.web.PageResponse;
import com.devfalco.nummia.household.HouseholdPeople;
import com.devfalco.nummia.household.PersonFilter;
import com.devfalco.nummia.transaction.dto.TransactionFilter;
import com.devfalco.nummia.transaction.dto.TransactionRequest;
import com.devfalco.nummia.transaction.dto.TransactionResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TransactionService {

    private final TransactionRepository repository;
    private final AccountService accounts;
    private final CategoryService categories;
    private final ApplicationEventPublisher events;
    private final AuditService audit;
    private final com.devfalco.nummia.security.CurrentUser currentUser;
    private final HouseholdPeople people;

    @Transactional(readOnly = true)
    public PageResponse<TransactionResponse> search(UUID userId, TransactionFilter filter, Pageable pageable) {
        if (filter.from() != null && filter.to() != null && filter.from().isAfter(filter.to())) {
            throw new BusinessException("A data inicial deve ser anterior à data final.");
        }
        Page<Transaction> page = repository.findAll(TransactionSpecifications.matching(userId, filter), pageable);
        return PageResponse.of(page, TransactionResponse::from);
    }

    /** No máximo este número de movimentações por exportação. */
    public static final int MAX_EXPORT = 50_000;

    /** CSV com as movimentações do filtro (todas, se não houver filtro), da mais antiga para a mais recente. */
    @Transactional
    public byte[] exportCsv(UUID userId, TransactionFilter filter) {
        return TransactionCsvExporter.export(findForExport(userId, filter), people.names(userId));
    }

    /** O mesmo que {@link #exportCsv}, em planilha .xlsx formatada. */
    @Transactional
    public byte[] exportXlsx(UUID userId, TransactionFilter filter) {
        return TransactionXlsxExporter.export(findForExport(userId, filter), people.names(userId), filter,
                java.time.LocalDate.now());
    }

    private List<Transaction> findForExport(UUID userId, TransactionFilter filter) {
        if (filter.from() != null && filter.to() != null && filter.from().isAfter(filter.to())) {
            throw new BusinessException("A data inicial deve ser anterior à data final.");
        }
        var pageable = PageRequest.of(0, MAX_EXPORT,
                org.springframework.data.domain.Sort.by("date", "createdAt"));
        List<Transaction> list = repository.findAll(TransactionSpecifications.matching(userId, filter), pageable)
                .getContent();
        audit.log(userId, "TRANSACTIONS_EXPORTED", "Transaction", null, list.size() + " movimentações");
        return list;
    }

    @Transactional(readOnly = true)
    public TransactionResponse find(UUID userId, UUID id) {
        return TransactionResponse.from(get(userId, id));
    }

    @Transactional(readOnly = true)
    public List<TransactionResponse> recent(UUID userId, java.time.YearMonth month, int limit, PersonFilter who) {
        java.time.LocalDate today = java.time.LocalDate.now(), end = month.atEndOfMonth();
        return repository.findRecent(userId, month.atDay(1), end.isAfter(today) ? today : end, who, PageRequest.of(0, limit)).stream()
                .map(TransactionResponse::from).toList();
    }

    @Transactional
    public TransactionResponse create(UUID userId, TransactionRequest req) {
        if (req.installments() != null && req.installments() > 1) {
            return createInstallments(userId, req);
        }
        return createSingle(userId, currentUser.idOrNull(), req);
    }

    /** Lançamento simples fora de uma requisição autenticada (ex.: WhatsApp), dizendo quem lançou. */
    @Transactional
    public TransactionResponse createSingle(UUID userId, UUID createdBy, TransactionRequest req) {
        Transaction t = new Transaction();
        t.setUserId(userId);
        t.setCreatedBy(createdBy);
        t.setPersonId(people.resolve(userId, req.person(), null, createdBy != null ? createdBy : userId));
        apply(userId, t, req);
        repository.save(t);
        audit.log(userId, "TRANSACTION_CREATED", "Transaction", t.getId(), t.getType() + " " + t.getAmount());
        publish(t);
        return TransactionResponse.from(t);
    }

    @Transactional
    public TransactionResponse update(UUID userId, UUID id, TransactionRequest req) {
        Transaction t = get(userId, id);
        if (t.getInstallmentGroup() != null && Boolean.TRUE.equals(req.recurring())) {
            throw new BusinessException("Uma parcela não pode ser recorrente.");
        }
        apply(userId, t, req);
        t.setPersonId(people.resolve(userId, req.person(), t.getPersonId(), t.getPersonId()));
        audit.log(userId, "TRANSACTION_UPDATED", "Transaction", t.getId(), t.getType() + " " + t.getAmount());
        publish(t);
        return TransactionResponse.from(t);
    }

    @Transactional
    public void delete(UUID userId, UUID id) {
        delete(userId, id, DeleteScope.THIS);
    }

    /** O que excluir quando a movimentação é parcela de uma compra parcelada. */
    public enum DeleteScope { THIS, FUTURE, ALL }

    @Transactional
    public void delete(UUID userId, UUID id, DeleteScope scope) {
        Transaction t = get(userId, id);
        if (t.getInstallmentGroup() == null || scope == DeleteScope.THIS) {
            repository.delete(t);
            audit.log(userId, "TRANSACTION_DELETED", "Transaction", id, t.getType() + " " + t.getAmount());
            return;
        }
        List<Transaction> parts = repository.findByUserIdAndInstallmentGroup(userId, t.getInstallmentGroup()).stream()
                .filter(p -> scope == DeleteScope.ALL || p.getInstallmentNumber() >= t.getInstallmentNumber())
                .toList();
        repository.deleteAll(parts);
        audit.log(userId, "INSTALLMENTS_DELETED", "Transaction", t.getInstallmentGroup(), parts.size() + " parcelas");
    }

    /**
     * Compra parcelada: o valor total vira N parcelas mensais, a primeira na data da compra. Os
     * centavos que sobram da divisão ficam na primeira parcela, para a soma bater com o total.
     */
    private TransactionResponse createInstallments(UUID userId, TransactionRequest req) {
        int n = req.installments();
        if (req.type() != TransactionType.EXPENSE) {
            throw new BusinessException("Só despesas podem ser parceladas.");
        }
        if (Boolean.TRUE.equals(req.recurring())) {
            throw new BusinessException("Uma compra parcelada não pode ser recorrente.");
        }
        java.math.BigDecimal total = Money.of(req.amount());
        java.math.BigDecimal part = total.divide(java.math.BigDecimal.valueOf(n), 2, java.math.RoundingMode.DOWN);
        if (part.signum() <= 0) {
            throw new BusinessException("Cada parcela deve ser de pelo menos R$ 0,01.");
        }
        java.math.BigDecimal first = total.subtract(part.multiply(java.math.BigDecimal.valueOf(n - 1)));
        UUID group = UUID.randomUUID();
        UUID person = people.resolve(userId, req.person(), null, currentPerson(userId));
        String description = req.description().trim();
        if (description.length() > 150) description = description.substring(0, 150).trim();
        List<Transaction> created = new java.util.ArrayList<>();
        for (int i = 1; i <= n; i++) {
            var single = new TransactionRequest(req.type(), i == 1 ? first : part,
                    description + " (" + i + "/" + n + ")", req.date().plusMonths(i - 1), req.accountId(),
                    null, req.categoryId(), req.notes(), false, null, null, req.ownMoney());
            Transaction t = new Transaction();
            t.setUserId(userId);
            t.setCreatedBy(currentUser.idOrNull());
            t.setPersonId(person);
            apply(userId, t, single);
            t.setInstallmentGroup(group);
            t.setInstallmentNumber(i);
            t.setInstallmentTotal(n);
            created.add(t);
        }
        repository.saveAll(created);
        audit.log(userId, "INSTALLMENTS_CREATED", "Transaction", group, n + "x " + total);
        created.forEach(this::publish);
        return TransactionResponse.from(created.getFirst());
    }

    /** Grava vários lançamentos da mesma pessoa de uma vez (importação de extrato). */
    @Transactional
    public int createAll(UUID userId, String requestedPerson, List<TransactionRequest> requests) {
        return createAll(userId, requestedPerson, requests, java.time.LocalDate.MIN).size();
    }

    /** @param alertsFrom lançamentos anteriores não geram aviso de orçamento */
    @Transactional
    public List<Transaction> createAll(UUID userId, String requestedPerson, List<TransactionRequest> requests,
                                       java.time.LocalDate alertsFrom) {
        UUID person = people.resolve(userId, requestedPerson, null, currentPerson(userId));
        List<Transaction> created = requests.stream().map(req -> {
            Transaction t = new Transaction();
            t.setUserId(userId);
            t.setCreatedBy(currentUser.idOrNull());
            t.setPersonId(person);
            apply(userId, t, req);
            return t;
        }).toList();
        repository.saveAll(created);
        audit.log(userId, "TRANSACTIONS_IMPORTED", "Transaction", null, created.size() + " movimentações");
        // Um aviso de orçamento por categoria e mês basta.
        created.stream()
                .filter(t -> t.getType() == TransactionType.EXPENSE && t.getCategory() != null
                        && !t.getDate().isBefore(alertsFrom))
                .map(t -> new TransactionChangedEvent(userId, t.getCategory().getId(), t.getDate().withDayOfMonth(1)))
                .distinct()
                .forEach(events::publishEvent);
        return created;
    }

    /** Quem está lançando; fora de uma requisição, o dono dos dados. */
    private UUID currentPerson(UUID ownerId) {
        UUID id = currentUser.idOrNull();
        return id != null ? id : ownerId;
    }

    private Transaction get(UUID userId, UUID id) {
        return repository.findByIdAndUserId(id, userId).orElseThrow(() -> NotFoundException.of("Movimentação"));
    }

    private void apply(UUID userId, Transaction t, TransactionRequest req) {
        FinancialAccount account = accounts.get(userId, req.accountId());
        t.setType(req.type());
        t.setAmount(Money.of(req.amount()));
        t.setDescription(req.description().trim());
        t.setNotes(req.notes());
        // também define a data (precisa comparar com a data anterior)
        applyRecurrence(t, Boolean.TRUE.equals(req.recurring()), req.date());
        t.setAccount(account);
        if (req.type() == TransactionType.TRANSFER) {
            t.setOwnMoney(null);
        } else if (req.ownMoney() != null) {
            t.setOwnMoney(req.ownMoney());
        }

        if (req.type() == TransactionType.TRANSFER) {
            if (req.destinationAccountId() == null) {
                throw new BusinessException("Transferências exigem a conta de destino.");
            }
            if (req.destinationAccountId().equals(req.accountId())) {
                throw new BusinessException("A conta de destino deve ser diferente da conta de origem.");
            }
            t.setDestinationAccount(accounts.get(userId, req.destinationAccountId()));
            t.setCategory(null);
        } else {
            if (req.categoryId() == null) {
                throw new BusinessException("Receitas e despesas exigem uma categoria.");
            }
            Category category = categories.get(userId, req.categoryId());
            CategoryType expected = req.type() == TransactionType.INCOME ? CategoryType.INCOME : CategoryType.EXPENSE;
            if (category.getType() != expected) {
                throw new BusinessException("A categoria informada não corresponde ao tipo da movimentação.");
            }
            t.setCategory(category);
            t.setDestinationAccount(null);
        }
    }

    /**
     * Ao marcar como recorrente, a movimentação vira a "cabeça" da série e o próximo mês é lançado
     * sozinho. Desmarcar encerra a série. Editar uma cópia antiga que continua recorrente não cria
     * outra série.
     */
    private static void applyRecurrence(Transaction t, boolean recurring, java.time.LocalDate date) {
        boolean wasRecurring = t.isRecurring();
        boolean wasHead = t.getNextOccurrence() != null;
        t.setRecurring(recurring);
        if (!recurring) {
            t.setNextOccurrence(null);
            t.setRecurrenceDay(null);
        } else if (!wasRecurring || wasHead) {
            int day = wasHead && t.getRecurrenceDay() != null && date.equals(t.getDate())
                    ? t.getRecurrenceDay() : date.getDayOfMonth();
            t.setRecurrenceDay(day);
            t.setNextOccurrence(Recurrence.next(date, day));
        }
        t.setDate(date);
    }

    private void publish(Transaction t) {
        if (t.getType() == TransactionType.EXPENSE && t.getCategory() != null) {
            events.publishEvent(new TransactionChangedEvent(t.getUserId(), t.getCategory().getId(), t.getDate()));
        }
    }
}
