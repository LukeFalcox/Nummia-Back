package com.devfalco.nummia.notification;

import com.devfalco.nummia.analysis.AnalysisService;
import com.devfalco.nummia.analysis.dto.PeriodComparison;
import com.devfalco.nummia.audit.AuditService;
import com.devfalco.nummia.config.NummiaProperties;
import com.devfalco.nummia.email.EmailService;
import com.devfalco.nummia.household.HouseholdMemberRepository;
import com.devfalco.nummia.user.User;
import com.devfalco.nummia.user.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.YearMonth;
import java.util.UUID;

/**
 * Resumo do mês anterior por e-mail, com link para a tela Relatórios. Fica desligado até
 * {@code nummia.mail.monthly-report.enabled=true}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MonthlyReportEmails {

    /** Fica na auditoria, com o mês em {@code details}, para que ninguém receba o mesmo resumo duas vezes. */
    static final String REPORT_SENT = "MONTHLY_REPORT_SENT";

    private final UserRepository users;
    private final HouseholdMemberRepository householdMembers;
    private final AnalysisService analysis;
    private final EmailService emails;
    private final AuditService audit;
    private final NummiaProperties properties;

    /**
     * Dia 1º às 8h30. Os dias 2 e 3 só alcançam quem ficou sem o resumo, por falha no envio ou
     * porque o servidor estava fora do ar no horário.
     */
    @Scheduled(cron = "${nummia.schedules.monthly-report-email:0 30 8 1-3 * *}", zone = "America/Sao_Paulo")
    public void sendPreviousMonth() {
        send(YearMonth.now().minusMonths(1));
    }

    void send(YearMonth month) {
        if (!properties.mail().monthlyReport().enabled()) {
            return;
        }
        for (User user : users.findWithoutMonthlyReport(REPORT_SENT, month.toString())) {
            try {
                sendTo(user, month);
            } catch (RuntimeException e) {
                log.warn("Falha no resumo por e-mail do usuário {}: {}", user.getId(), e.getMessage());
            }
        }
    }

    private void sendTo(User user, YearMonth month) {
        // Na conta família, o relatório é o do dono dos dados, como na tela.
        UUID dataOwner = householdMembers.findOwnerIdByMemberId(user.getId()).orElse(user.getId());
        PeriodComparison report = analysis.compare(dataOwner, month);
        if (report.currentIncome().signum() == 0 && report.currentExpense().signum() == 0) {
            return;
        }
        String link = properties.frontendUrl() + "/relatorios?mes=" + month
                + "&utm_source=email&utm_medium=email&utm_campaign=resumo-mensal";
        if (emails.sendMonthlyReport(user.getEmail(), user.getName(), report, link,
                properties.frontendUrl() + "/configuracoes")) {
            audit.log(user.getId(), REPORT_SENT, null, null, month.toString());
        }
    }
}
