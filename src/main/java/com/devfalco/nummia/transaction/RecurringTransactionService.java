package com.devfalco.nummia.transaction;

import com.devfalco.nummia.audit.AuditService;
import com.devfalco.nummia.notification.NotificationService;
import com.devfalco.nummia.notification.NotificationType;
import com.devfalco.nummia.notification.Severity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.UUID;

/**
 * Lança sozinho as movimentações recorrentes: quando chega a data da próxima ocorrência de uma
 * série, cria a movimentação do mês (mesmo valor, conta, categoria e descrição), que passa a ser
 * a "cabeça" da série. Se a cobrança do mês já entrou (pelo extrato ou à mão), ela mesma vira a cabeça,
 * para o gasto não contar duas vezes. Se a API ficou parada, recupera os meses atrasados (até 12 por vez).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecurringTransactionService {

    static final int MAX_CATCH_UP = 12;
    /** A cobrança pode vir alguns dias antes do dia previsto. */
    static final int EARLY_DAYS = 7;
    private static final DateTimeFormatter BR_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final TransactionRepository repository;
    private final NotificationService notifications;
    private final ApplicationEventPublisher events;
    private final AuditService audit;

    /** Gera os lançamentos vencidos de uma série. Devolve quantos foram criados. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int generate(UUID headId, LocalDate today) {
        Transaction head = repository.findById(headId).orElse(null);
        int created = 0, rounds = 0;
        while (head != null && head.getNextOccurrence() != null && !head.getNextOccurrence().isAfter(today)
                && rounds++ < MAX_CATCH_UP) {
            if (head.getAccount().isArchived()
                    || (head.getDestinationAccount() != null && head.getDestinationAccount().isArchived())
                    || (head.getCategory() != null && head.getCategory().isArchived())) {
                // conta ou categoria arquivada: encerra a série
                head.setNextOccurrence(null);
                break;
            }
            Transaction existing = alreadyThere(head);
            if (existing != null) {
                int day = recurrenceDay(head);
                existing.setRecurring(true);
                existing.setRecurrenceDay(day);
                existing.setNextOccurrence(Recurrence.next(head.getNextOccurrence(), day));
                head.setNextOccurrence(null);
                head = existing;
                continue;
            }
            Transaction copy = copyOf(head);
            head.setNextOccurrence(null);
            repository.save(copy);
            created++;
            if (copy.getType() == TransactionType.EXPENSE && copy.getCategory() != null) {
                events.publishEvent(new TransactionChangedEvent(copy.getUserId(), copy.getCategory().getId(), copy.getDate()));
            }
            notifications.notify(copy.getUserId(), NotificationType.RECURRING_CREATED, Severity.INFO,
                    "Lançamento recorrente: " + copy.getDescription(),
                    "Lançamos \"%s\" (R$ %s) em %s, como todo mês. Se não aconteceu, edite ou exclua na tela de movimentações."
                            .formatted(copy.getDescription(), copy.getAmount(), copy.getDate().format(BR_DATE)),
                    "recurring-created:" + copy.getId());
            head = copy;
        }
        if (created > 0) {
            audit.log(head.getUserId(), "RECURRING_GENERATED", "Transaction", head.getId(), created + " lançamento(s)");
        }
        return created;
    }

    /** A cobrança deste mês que já está na conta: mesmo valor, descrição parecida, até uma semana antes. */
    private Transaction alreadyThere(Transaction head) {
        if (head.getType() == TransactionType.TRANSFER) return null;
        LocalDate due = head.getNextOccurrence();
        return repository.findByAmountAndPeriod(head.getUserId(), head.getType(), head.getAmount(),
                        due.minusDays(EARLY_DAYS), due).stream()
                .filter(t -> !t.getId().equals(head.getId()) && !t.isRecurring() && t.getInstallmentGroup() == null
                        && t.getAccount().getId().equals(head.getAccount().getId())
                        && SimilarDescription.similar(head.getDescription(), t.getDescription()))
                .max(Comparator.comparing(Transaction::getDate)).orElse(null);
    }

    private static int recurrenceDay(Transaction head) {
        return head.getRecurrenceDay() != null ? head.getRecurrenceDay() : head.getDate().getDayOfMonth();
    }

    private static Transaction copyOf(Transaction head) {
        int day = recurrenceDay(head);
        Transaction t = new Transaction();
        t.setUserId(head.getUserId());
        t.setPersonId(head.getPersonId());
        t.setAccount(head.getAccount());
        t.setDestinationAccount(head.getDestinationAccount());
        t.setCategory(head.getCategory());
        t.setType(head.getType());
        t.setOwnMoney(head.getOwnMoney());
        t.setAmount(head.getAmount());
        t.setDescription(head.getDescription());
        t.setNotes(head.getNotes());
        t.setDate(head.getNextOccurrence());
        t.setRecurring(true);
        t.setRecurrenceDay(day);
        t.setNextOccurrence(Recurrence.next(t.getDate(), day));
        return t;
    }
}
