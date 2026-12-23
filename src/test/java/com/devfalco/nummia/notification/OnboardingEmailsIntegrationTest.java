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
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties = "nummia.mail.onboarding.enabled=true")
class OnboardingEmailsIntegrationTest extends IntegrationTest {

    @MockitoBean
    EmailService emails;
    @Autowired
    OnboardingEmails onboarding;
    @Autowired
    JdbcTemplate jdbc;

    @Test
    void welcomesOnlyWhoCompletedTheSignup() throws Exception {
        String email = address();
        register(email);
        register(email, 409);
        verify(emails, times(1)).sendWelcome(eq(email), eq("Ana Souza"), contains("/dashboard?"));
    }

    @Test
    void remindsOnceWhoHasNoTransactionsAfterTwoDays() throws Exception {
        accepts(true);
        String idle = address();
        register(idle);
        aged(idle, 3);
        String recent = address();
        register(recent);
        aged(recent, 1);
        String old = address();
        register(old);
        aged(old, 40);
        String active = address();
        String token = register(active);
        createTransaction(token, "EXPENSE", "10.00", LocalDate.now().toString(),
                createAccount(token, "Banco", "0"), categoryId(token, "EXPENSE", "Lazer"));
        aged(active, 3);
        String optedOut = address();
        register(optedOut);
        aged(optedOut, 3);
        jdbc.update("update users set notifications_enabled = false where email = ?", optedOut);
        String testAccount = "conta-" + UUID.randomUUID() + "@nummia.test";
        register(testAccount);
        aged(testAccount, 3);

        onboarding.remindFirstExpense();
        onboarding.remindFirstExpense();

        reminded(idle, 1);
        for (String other : new String[]{recent, old, active, optedOut, testAccount}) {
            reminded(other, 0);
        }
    }

    @Test
    void triesAgainWhenTheMailServerFails() throws Exception {
        String email = address();
        register(email);
        aged(email, 3);

        accepts(false);
        onboarding.remindFirstExpense();
        accepts(true);
        onboarding.remindFirstExpense();
        onboarding.remindFirstExpense();

        reminded(email, 2);
    }

    private void accepts(boolean accepted) {
        when(emails.sendFirstExpenseReminder(anyString(), anyString(), anyString(), anyString())).thenReturn(accepted);
    }

    private void reminded(String email, int count) {
        verify(emails, count == 0 ? never() : times(count))
                .sendFirstExpenseReminder(eq(email), anyString(), anyString(), anyString());
    }

    private void aged(String email, int days) {
        jdbc.update("update users set created_at = ? where email = ?",
                Timestamp.from(Instant.now().minus(Duration.ofDays(days))), email);
    }

    private static String address() {
        return "novo-" + UUID.randomUUID() + "@exemplo.com";
    }

    private String register(String email) throws Exception {
        return JsonPath.read(register(email, 201), "$.accessToken");
    }

    private String register(String email, int expected) throws Exception {
        return mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Ana Souza","email":"%s","password":"senha1234"}""".formatted(email)))
                .andExpect(status().is(expected))
                .andReturn().getResponse().getContentAsString();
    }
}
