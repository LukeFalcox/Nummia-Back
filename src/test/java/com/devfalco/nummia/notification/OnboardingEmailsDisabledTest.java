package com.devfalco.nummia.notification;

import com.devfalco.nummia.email.EmailService;
import com.devfalco.nummia.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.mockito.Mockito.verifyNoInteractions;

/** Sem ONBOARDING_EMAILS_ENABLED, nenhum dos dois e-mails sai. */
class OnboardingEmailsDisabledTest extends IntegrationTest {

    @MockitoBean
    EmailService emails;
    @Autowired
    OnboardingEmails onboarding;

    @Test
    void sendsNothingByDefault() throws Exception {
        registerUser();
        onboarding.remindFirstExpense();
        verifyNoInteractions(emails);
    }
}
