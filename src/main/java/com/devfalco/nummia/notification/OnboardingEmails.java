package com.devfalco.nummia.notification;

import com.devfalco.nummia.audit.AuditService;
import com.devfalco.nummia.auth.UserRegisteredEvent;
import com.devfalco.nummia.config.NummiaProperties;
import com.devfalco.nummia.email.EmailService;
import com.devfalco.nummia.user.User;
import com.devfalco.nummia.user.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Instant;

/**
 * E-mails para quem acabou de se cadastrar: boas-vindas na hora e um único lembrete para quem
 * não lançou nada. Ficam desligados até {@code nummia.mail.onboarding.enabled=true}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OnboardingEmails {

    /** Fica na auditoria para que ninguém receba o lembrete duas vezes. */
    static final String REMINDER_SENT = "FIRST_EXPENSE_REMINDER_SENT";

    private final UserRepository users;
    private final EmailService emails;
    private final AuditService audit;
    private final NummiaProperties properties;

    @TransactionalEventListener
    public void onUserRegistered(UserRegisteredEvent event) {
        if (properties.mail().onboarding().enabled()) {
            emails.sendWelcome(event.email(), event.name(), dashboardLink("boas-vindas"));
        }
    }

    /** Todo dia às 10h; quem não recebeu por falha no envio entra de novo no dia seguinte. */
    @Scheduled(cron = "${nummia.schedules.first-expense-reminder:0 0 10 * * *}", zone = "America/Sao_Paulo")
    public void remindFirstExpense() {
        var config = properties.mail().onboarding();
        if (!config.enabled()) {
            return;
        }
        Instant now = Instant.now();
        for (User user : users.findWithoutTransactions(
                now.minus(config.reminderMaxAge()), now.minus(config.reminderAfter()), REMINDER_SENT)) {
            boolean sent = emails.sendFirstExpenseReminder(user.getEmail(), user.getName(),
                    dashboardLink("primeiro-gasto"), properties.frontendUrl() + "/configuracoes");
            if (sent) {
                audit.log(user.getId(), REMINDER_SENT);
            }
        }
    }

    private String dashboardLink(String campaign) {
        return properties.frontendUrl() + "/dashboard?utm_source=email&utm_medium=email&utm_campaign=" + campaign;
    }
}
