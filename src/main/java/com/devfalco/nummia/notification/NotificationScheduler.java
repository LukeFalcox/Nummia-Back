package com.devfalco.nummia.notification;

import com.devfalco.nummia.common.Money;
import com.devfalco.nummia.common.Periods;
import com.devfalco.nummia.transaction.Transaction;
import com.devfalco.nummia.transaction.TransactionRepository;
import com.devfalco.nummia.transaction.TransactionType;
import com.devfalco.nummia.user.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;

/** Rotinas periódicas do Agente de Notificações (resumos mensais e despesas recorrentes). */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationScheduler {

    private static final int RECURRING_REMINDER_DAYS = 3;
    private static final java.time.format.DateTimeFormatter BR_DATE =
            java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final UserRepository users;
    private final TransactionRepository transactions;
    private final NotificationService notifications;
    private final com.devfalco.nummia.bill.BillRepository bills;
    private final com.devfalco.nummia.account.AccountService accounts;

    /** Todo dia 1º às 08h: resumo do mês anterior. */
    @Scheduled(cron = "${nummia.schedules.monthly-summary:0 0 8 1 * *}")
    public void monthlySummaries() {
        YearMonth previous = YearMonth.now().minusMonths(1);
        for (UUID userId : users.findIdsWithNotificationsEnabled()) {
            try {
                sendMonthlySummary(userId, previous);
            } catch (RuntimeException e) {
                log.warn("Falha no resumo mensal do usuário {}: {}", userId, e.getMessage());
            }
        }
    }

    /** Diariamente às 09h: lembra despesas recorrentes que vencem nos próximos dias. */
    @Scheduled(cron = "${nummia.schedules.recurring-reminders:0 0 9 * * *}")
    public void recurringReminders() {
        LocalDate today = LocalDate.now();
        for (UUID userId : users.findIdsWithNotificationsEnabled()) {
            try {
                sendRecurringReminders(userId, today);
                sendBillReminders(userId, today);
                sendInvoiceReminders(userId, today);
            } catch (RuntimeException e) {
                log.warn("Falha nos lembretes recorrentes do usuário {}: {}", userId, e.getMessage());
            }
        }
    }

    @Transactional
    public void sendMonthlySummary(UUID userId, YearMonth month) {
        LocalDate from = Periods.start(month);
        LocalDate to = Periods.end(month);
        BigDecimal income = Money.of(transactions.sumByType(userId, TransactionType.INCOME, from, to));
        BigDecimal expense = Money.of(transactions.sumByType(userId, TransactionType.EXPENSE, from, to));
        if (income.signum() == 0 && expense.signum() == 0) {
            return;
        }
        BigDecimal result = income.subtract(expense);
        String outcome = result.signum() >= 0 ? "economizou " + Money.format(result) : "gastou " + Money.format(result.negate()) + " a mais do que recebeu";
        notifications.notify(userId, NotificationType.MONTHLY_SUMMARY, Severity.INFO,
                "Resumo de " + Periods.format(month),
                "Receitas: %s | Despesas: %s. Você %s. Veja o mês completo em Relatórios."
                        .formatted(Money.format(income), Money.format(expense), outcome),
                "monthly-summary:" + month);
    }

    /** Contas a pagar pendentes que vencem em até 3 dias ou já venceram (um aviso por conta e dia de vencimento). */
    @Transactional
    public void sendBillReminders(UUID userId, LocalDate today) {
        for (var b : bills.findPendingUntil(userId, today.plusDays(RECURRING_REMINDER_DAYS))) {
            if (b.getType() != TransactionType.EXPENSE) continue;
            boolean late = b.getDueDate().isBefore(today);
            String when = late ? "venceu em " + b.getDueDate().format(BR_DATE)
                    : b.getDueDate().equals(today) ? "vence hoje" : "vence em " + b.getDueDate().format(BR_DATE);
            notifications.notify(userId, NotificationType.BILL_DUE, late ? Severity.WARNING : Severity.INFO,
                    (late ? "Conta vencida: " : "Conta a pagar: ") + b.getDescription(),
                    "\"%s\" (R$ %s) %s. Marque como paga em Contas a pagar quando pagar."
                            .formatted(b.getDescription(), b.getAmount(), when),
                    "bill:" + b.getId() + (late ? ":late" : ":soon"));
        }
    }

    /** Faturas de cartão fechadas e não pagas que vencem em até 3 dias ou já venceram. */
    @Transactional
    public void sendInvoiceReminders(UUID userId, LocalDate today) {
        for (var a : accounts.list(userId, false)) {
            var card = a.card();
            if (card == null || card.closedDueDate() == null || card.closedInvoice().signum() == 0
                    || card.closedDueDate().isAfter(today.plusDays(RECURRING_REMINDER_DAYS))) {
                continue;
            }
            LocalDate due = card.closedDueDate();
            boolean late = due.isBefore(today);
            String when = late ? "venceu em " + due.format(BR_DATE)
                    : due.equals(today) ? "vence hoje" : "vence em " + due.format(BR_DATE);
            notifications.notify(userId, NotificationType.BILL_DUE, late ? Severity.WARNING : Severity.INFO,
                    (late ? "Fatura vencida: " : "Fatura a pagar: ") + a.name(),
                    "A fatura do cartão %s (%s) %s. Ao pagar, lance uma transferência da sua conta para o cartão."
                            .formatted(a.name(), String.format(java.util.Locale.of("pt", "BR"), "R$ %,.2f", card.closedInvoice()), when),
                    "invoice:" + a.id() + ":" + due + (late ? ":late" : ":soon"));
        }
    }

    @Transactional
    public void sendRecurringReminders(UUID userId, LocalDate today) {
        for (Transaction t : transactions.findUpcomingRecurringExpenses(userId, today.plusDays(1),
                today.plusDays(RECURRING_REMINDER_DAYS))) {
            LocalDate due = t.getNextOccurrence();
            notifications.notify(userId, NotificationType.RECURRING_EXPENSE, Severity.INFO,
                    "Despesa recorrente: " + t.getDescription(),
                    "A despesa \"%s\" (R$ %s) será lançada automaticamente em %s. Confira se há saldo na conta."
                            .formatted(t.getDescription(), t.getAmount(), due.format(BR_DATE)),
                    "recurring:" + t.getId() + ":" + due);
        }
    }
}
