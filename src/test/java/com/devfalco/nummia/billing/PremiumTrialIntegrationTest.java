package com.devfalco.nummia.billing;

import com.devfalco.nummia.billing.asaas.AsaasClient;
import com.devfalco.nummia.household.HouseholdMember;
import com.devfalco.nummia.household.HouseholdMemberRepository;
import com.devfalco.nummia.support.IntegrationTest;
import com.devfalco.nummia.user.User;
import com.devfalco.nummia.user.UserRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties = {
        "nummia.billing.premium-trial-days=14",
        "nummia.billing.free-max-accounts=2"
})
class PremiumTrialIntegrationTest extends IntegrationTest {

    @MockitoBean
    AsaasClient asaas;
    @Autowired
    UserRepository users;
    @Autowired
    SubscriptionRepository subscriptions;
    @Autowired
    HouseholdMemberRepository members;

    @Test
    void newAccountIsPremiumFor14DaysAndThenGoesBackToFreeKeepingItsData() throws Exception {
        String token = registerUser();
        LocalDate today = PlanService.today();
        getJson(token, "/api/billing/plan").andExpect(status().isOk())
                .andExpect(jsonPath("$.plan").value("PREMIUM"))
                .andExpect(jsonPath("$.premiumSource").value("TRIAL"))
                .andExpect(jsonPath("$.trialEndsOn").value(today.plusDays(14).toString()))
                .andExpect(jsonPath("$.subscription").doesNotExist())
                .andExpect(jsonPath("$.usage.accounts.max").doesNotExist());
        for (int i = 1; i <= 3; i++) {
            createAccount(token, "Conta " + i, "10");
        }

        // o último dia ainda vale
        setTrialEnd(token, today);
        getJson(token, "/api/billing/plan").andExpect(jsonPath("$.plan").value("PREMIUM"));

        // acabou: Grátis, com as 3 contas no lugar, mas sem poder criar a quarta
        setTrialEnd(token, today.minusDays(1));
        getJson(token, "/api/billing/plan")
                .andExpect(jsonPath("$.plan").value("FREE"))
                .andExpect(jsonPath("$.premiumSource").doesNotExist())
                .andExpect(jsonPath("$.trialEndsOn").value(today.minusDays(1).toString()))
                .andExpect(jsonPath("$.usage.accounts.used").value(3));
        getJson(token, "/api/accounts").andExpect(jsonPath("$.length()").value(3));
        postJson(token, "/api/accounts", """
                {"name":"Conta 4","type":"CHECKING","initialBalance":0}""").andExpect(status().isPaymentRequired());
    }

    @Test
    void subscribingDuringTheTrialKeepsTheRemainingDays() throws Exception {
        String token = registerUser();
        LocalDate trialEnd = PlanService.today().plusDays(14);
        when(asaas.enabled()).thenReturn(true);
        when(asaas.createCustomer(anyString(), anyString(), anyString(), anyString())).thenReturn("cus_t");
        when(asaas.createSubscription(anyString(), any(), any(), any(), anyString(), anyString())).thenReturn("sub_t");
        when(asaas.subscriptionPayments("sub_t")).thenReturn(List.of(payment("PENDING", trialEnd)));

        postJson(token, "/api/billing/checkout", """
                {"cycle":"MONTHLY","cpfCnpj":"529.982.247-25"}""").andExpect(status().isOk());
        verify(asaas).createSubscription(eq("cus_t"), eq(BillingCycle.MONTHLY), any(), eq(trialEnd),
                anyString(), anyString());
        getJson(token, "/api/billing/plan")
                .andExpect(jsonPath("$.premiumSource").value("TRIAL"))
                .andExpect(jsonPath("$.subscription.status").value("PENDING"));

        when(asaas.subscriptionPayments("sub_t")).thenReturn(List.of(payment("RECEIVED", trialEnd)));
        Subscription sub = subscriptions.findByProviderSubscriptionId("sub_t").orElseThrow();
        sub.setLastSyncedAt(null);
        subscriptions.save(sub);
        getJson(token, "/api/billing/plan")
                .andExpect(jsonPath("$.premiumSource").value("SUBSCRIPTION"))
                .andExpect(jsonPath("$.subscription.currentPeriodEnd").value(trialEnd.plusMonths(1).toString()));
    }

    @Test
    void familyOfALifetimeOwnerIsPremiumWhileInTheFamily() throws Exception {
        String owner = registerUser();
        String member = registerUser();
        setTrialEnd(owner, null);
        setTrialEnd(member, null);
        Subscription lifetime = new Subscription();
        lifetime.setUserId(id(owner));
        lifetime.setProvider("MANUAL");
        lifetime.setStatus(SubscriptionStatus.ACTIVE);
        lifetime.setCurrentPeriodEnd(LocalDate.of(9999, 12, 31));
        subscriptions.save(lifetime);
        getJson(owner, "/api/billing/plan").andExpect(jsonPath("$.premiumSource").value("LIFETIME"));
        getJson(member, "/api/billing/plan").andExpect(jsonPath("$.plan").value("FREE"));

        HouseholdMember m = new HouseholdMember();
        m.setOwnerId(id(owner));
        m.setMemberId(id(member));
        m.setCreatedAt(Instant.now());
        members.save(m);
        getJson(member, "/api/billing/plan")
                .andExpect(jsonPath("$.plan").value("PREMIUM"))
                .andExpect(jsonPath("$.premiumSource").value("FAMILY"))
                .andExpect(jsonPath("$.usage.accounts.max").doesNotExist());
    }

    private UUID id(String token) throws Exception {
        return UUID.fromString(JsonPath.read(getJson(token, "/api/users/me")
                .andReturn().getResponse().getContentAsString(), "$.id"));
    }

    private void setTrialEnd(String token, LocalDate end) throws Exception {
        User user = users.findById(id(token)).orElseThrow();
        user.setPremiumTrialEndsOn(end);
        users.save(user);
    }

    private static AsaasClient.Payment payment(String status, LocalDate dueDate) {
        return new AsaasClient.Payment("pay_t", status, dueDate, "https://sandbox.asaas.com/i/t",
                new BigDecimal("14.90"));
    }
}
