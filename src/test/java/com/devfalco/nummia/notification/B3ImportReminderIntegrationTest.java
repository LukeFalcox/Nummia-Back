package com.devfalco.nummia.notification;

import com.devfalco.nummia.email.EmailService;
import com.devfalco.nummia.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties = "nummia.mail.b3-import-reminder.enabled=true")
class B3ImportReminderIntegrationTest extends IntegrationTest {

    @MockitoBean
    EmailService emails;
    @Autowired
    B3ImportReminder reminder;
    @Autowired
    JdbcTemplate jdbc;

    @Test
    void remindsOncePerMonthOnlyWhoUsesB3AndDidNotImportRecently() throws Exception {
        accepts(true);
        String due = imported(address(), 40);
        String recent = imported(address(), 40);
        movement(recent, 5);
        String neverImported = address();
        register(neverImported);
        String optedOut = imported(address(), 40);
        jdbc.update("update users set notifications_enabled = false where email = ?", optedOut);
        String testAccount = imported("conta-" + UUID.randomUUID() + "@nummia.test", 40);

        reminder.remindAll();
        reminder.remindAll();

        verify(emails, times(1)).sendB3ImportReminder(eq(due), eq("Ana Souza"),
                contains("/investimentos?importar=b3&utm_source=email"), contains("/configuracoes"));
        assertThat(notices(due)).isEqualTo(1);
        for (String other : new String[]{recent, neverImported, optedOut, testAccount}) {
            sent(other, 0);
            assertThat(notices(other)).isZero();
        }

        reminder.remindAll(YearMonth.now().plusMonths(1));
        sent(due, 2);
        assertThat(notices(due)).isEqualTo(2);
    }

    @Test
    void triesTheEmailAgainWithoutRepeatingTheNotice() throws Exception {
        String email = imported(address(), 40);
        accepts(false);
        reminder.remindAll();
        accepts(true);
        reminder.remindAll();
        reminder.remindAll();
        sent(email, 2);
        assertThat(notices(email)).isEqualTo(1);
    }

    private void accepts(boolean accepted) {
        when(emails.sendB3ImportReminder(anyString(), anyString(), anyString(), anyString())).thenReturn(accepted);
    }

    private void sent(String email, int count) {
        verify(emails, count == 0 ? never() : times(count))
                .sendB3ImportReminder(eq(email), anyString(), anyString(), anyString());
    }

    private int notices(String email) {
        return jdbc.queryForObject("""
                select count(*) from notifications n join users u on u.id = n.user_id
                where u.email = ? and n.type = 'B3_IMPORT_REMINDER'""", Integer.class, email);
    }

    private static String address() {
        return "b3-" + UUID.randomUUID() + "@exemplo.com";
    }

    private String imported(String email, int daysAgo) throws Exception {
        register(email);
        movement(email, daysAgo);
        return email;
    }

    private void movement(String email, int daysAgo) {
        Timestamp at = Timestamp.from(Instant.now().minus(daysAgo, ChronoUnit.DAYS));
        jdbc.update("""
                insert into investment_movements (id, user_id, date, credit, kind, product, ticker, quantity, amount,
                                                  created_at, updated_at)
                values (?, (select id from users where email = ?), ?, true, 'rendimento', 'ABCD11 - FUNDO A', 'ABCD11',
                        10, 10, ?, ?)""",
                UUID.randomUUID(), email, LocalDate.now().minusDays(daysAgo), at, at);
    }

    private void register(String email) throws Exception {
        JsonPath.read(mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Ana Souza","email":"%s","password":"senha1234"}""".formatted(email)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.accessToken");
    }
}
