package com.devfalco.nummia.notification;

import com.devfalco.nummia.audit.AuditService;
import com.devfalco.nummia.config.NummiaProperties;
import com.devfalco.nummia.email.EmailService;
import com.devfalco.nummia.user.User;
import com.devfalco.nummia.user.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;

/**
 * Lembrete mensal para quem usa a planilha da B3 importar de novo. {@link #remind(User, YearMonth)}
 * é o único ponto de disparo: um canal novo (como a notificação do celular) entra ali.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class B3ImportReminder {

    /** Fica na auditoria, com o mês em {@code details}, para que ninguém receba o mesmo e-mail duas vezes. */
    static final String REMINDER_SENT = "B3_IMPORT_REMINDER_SENT";
    /** Quem importou há menos tempo que isso não precisa do lembrete. */
    static final Duration RECENT_IMPORT = Duration.ofDays(20);
    /** Tela que já abre a janela de importação. */
    static final String IMPORT_PATH = "/investimentos?importar=b3";

    private final UserRepository users;
    private final NotificationService notifications;
    private final EmailService emails;
    private final AuditService audit;
    private final NummiaProperties properties;

    /**
     * Dia 5 às 9h, quando os proventos do mês anterior já estão na B3. Os dias 6 e 7 só alcançam
     * quem ficou sem o lembrete, por falha no envio ou porque o servidor estava fora do ar.
     */
    @Scheduled(cron = "${nummia.schedules.b3-import-reminder:0 0 9 5-7 * *}", zone = "America/Sao_Paulo")
    public void remindAll() {
        remindAll(YearMonth.now());
    }

    void remindAll(YearMonth month) {
        for (User user : users.findDueForB3Import(REMINDER_SENT, month.toString(), Instant.now().minus(RECENT_IMPORT))) {
            try {
                remind(user, month);
            } catch (RuntimeException e) {
                log.warn("Falha no lembrete da B3 do usuário {}: {}", user.getId(), e.getMessage());
            }
        }
    }

    /** Avisa uma pessoa por todos os canais ligados. Cada canal cuida de não repetir no mês. */
    void remind(User user, YearMonth month) {
        notifications.notify(user.getId(), NotificationType.B3_IMPORT_REMINDER, Severity.INFO,
                "Hora de atualizar seus investimentos",
                "Importe as planilhas de Posição e Movimentação da B3 para ver os proventos do último mês.",
                "b3-import:" + month);
        if (properties.mail().b3ImportReminder().enabled()) {
            String link = properties.frontendUrl() + IMPORT_PATH
                    + "&utm_source=email&utm_medium=email&utm_campaign=lembrete-b3";
            if (emails.sendB3ImportReminder(user.getEmail(), user.getName(), link,
                    properties.frontendUrl() + "/configuracoes")) {
                audit.log(user.getId(), REMINDER_SENT, null, null, month.toString());
            }
        }
    }
}
