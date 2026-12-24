package com.devfalco.nummia.notification;

import com.devfalco.nummia.email.EmailService;
import com.devfalco.nummia.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.YearMonth;

import static org.mockito.Mockito.verifyNoInteractions;

/** Sem ONBOARDING_EMAILS_ENABLED e MONTHLY_REPORT_EMAILS_ENABLED, nenhum desses e-mails sai. */
class OnboardingEmailsDisabledTest extends IntegrationTest {

    @MockitoBean
    EmailService emails;
    @Autowired
    OnboardingEmails onboarding;

    @Autowired
    MonthlyReportEmails reports;

    @Test
    void sendsNothingByDefault() throws Exception {
        String token = registerUser();
        createTransaction(token, "EXPENSE", "10.00", YearMonth.now().minusMonths(1).atDay(10).toString(),
                createAccount(token, "Banco", "0"), categoryId(token, "EXPENSE", "Lazer"));
        onboarding.remindFirstExpense();
        reports.sendPreviousMonth();
        verifyNoInteractions(emails);
    }
}
