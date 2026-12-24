package com.devfalco.nummia.notification;

import com.devfalco.nummia.analysis.dto.PeriodComparison;
import com.devfalco.nummia.email.EmailService;
import com.devfalco.nummia.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.YearMonth;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties = "nummia.mail.monthly-report.enabled=true")
class MonthlyReportEmailsIntegrationTest extends IntegrationTest {

    private static final YearMonth MONTH = YearMonth.now().minusMonths(1);

    @MockitoBean
    EmailService emails;
    @Autowired
    MonthlyReportEmails reports;
    @Autowired
    JdbcTemplate jdbc;

    @Test
    void sendsOncePerMonthOnlyToWhoUsedTheAppAndAcceptsNotifications() throws Exception {
        accepts(true);
        String active = withExpense(address());
        String idle = address();
        register(idle);
        String optedOut = withExpense(address());
        jdbc.update("update users set notifications_enabled = false where email = ?", optedOut);
        String testAccount = withExpense("conta-" + UUID.randomUUID() + "@nummia.test");

        reports.sendPreviousMonth();
        reports.sendPreviousMonth();

        ArgumentCaptor<PeriodComparison> report = ArgumentCaptor.forClass(PeriodComparison.class);
        verify(emails, times(1)).sendMonthlyReport(eq(active), eq("Ana Souza"), report.capture(),
                contains("/relatorios?mes=" + MONTH + "&"), contains("/configuracoes"));
        assertThat(report.getValue().currentExpense()).isEqualByComparingTo("80");
        for (String other : new String[]{idle, optedOut, testAccount}) {
            sent(other, 0);
        }

        // Outro mês é outro resumo.
        reports.send(MONTH.plusMonths(1));
        sent(active, 1);
        reports.send(MONTH.minusMonths(1));
        sent(active, 2);
    }

    @Test
    void triesAgainWhenTheMailServerFails() throws Exception {
        String email = withExpense(address());
        accepts(false);
        reports.sendPreviousMonth();
        accepts(true);
        reports.sendPreviousMonth();
        reports.sendPreviousMonth();
        sent(email, 2);
    }

    @Test
    void householdMemberGetsTheReportOfTheSharedData() throws Exception {
        accepts(true);
        String owner = withExpense(address());
        String member = address();
        register(member);
        jdbc.update("""
                insert into household_members (id, owner_id, member_id, created_at)
                values (?, (select id from users where email = ?), (select id from users where email = ?), now())""",
                UUID.randomUUID(), owner, member);

        reports.sendPreviousMonth();

        sent(owner, 1);
        sent(member, 1);
    }

    private void accepts(boolean accepted) {
        when(emails.sendMonthlyReport(anyString(), anyString(), any(), anyString(), anyString())).thenReturn(accepted);
    }

    private void sent(String email, int count) {
        verify(emails, count == 0 ? never() : times(count))
                .sendMonthlyReport(eq(email), anyString(), any(), anyString(), anyString());
    }

    private static String address() {
        return "relatorio-" + UUID.randomUUID() + "@exemplo.com";
    }

    /** Conta com um gasto de 80 no mês do relatório e um de 50 no anterior. */
    private String withExpense(String email) throws Exception {
        String token = register(email);
        String account = createAccount(token, "Banco", "0");
        String category = categoryId(token, "EXPENSE", "Lazer");
        createTransaction(token, "EXPENSE", "80.00", MONTH.atDay(10).toString(), account, category);
        createTransaction(token, "EXPENSE", "50.00", MONTH.minusMonths(1).atDay(10).toString(), account, category);
        return email;
    }

    private String register(String email) throws Exception {
        return JsonPath.read(mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Ana Souza","email":"%s","password":"senha1234"}""".formatted(email)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.accessToken");
    }
}
