package com.devfalco.nummia.billing;

import com.devfalco.nummia.billing.asaas.AsaasClient;
import com.devfalco.nummia.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties = {
        "nummia.billing.free-max-accounts=2",
        "nummia.billing.free-max-goals=2",
        "nummia.billing.free-max-assistant-questions=2",
        "nummia.billing.asaas.webhook-token=token-do-webhook"
})
class BillingIntegrationTest extends IntegrationTest {

    /** CPF válido gerado para testes. */
    private static final String CPF = "529.982.247-25";
    private static final String INVOICE = "https://sandbox.asaas.com/i/abc123";

    @MockitoBean
    AsaasClient asaas;

    @BeforeEach
    void enableAsaas() {
        when(asaas.enabled()).thenReturn(true);
    }

    @Test
    void freePlanLimitsAccountsAndGoalsAndAssistantQuestions() throws Exception {
        String token = registerUser();

        getJson(token, "/api/billing/plan").andExpect(status().isOk())
                .andExpect(jsonPath("$.plan").value("FREE"))
                .andExpect(jsonPath("$.prices.monthly").value(14.90))
                .andExpect(jsonPath("$.prices.yearly").value(149.00))
                .andExpect(jsonPath("$.usage.accounts.max").value(2))
                .andExpect(jsonPath("$.billingEnabled").value(true));

        createAccount(token, "Conta 1", "0");
        String second = createAccount(token, "Conta 2", "0");
        postJson(token, "/api/accounts", account("Conta 3"))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.code").value("PLAN_LIMIT_REACHED"))
                .andExpect(jsonPath("$.limit").value("ACCOUNTS"));

        // arquivar libera espaço; desarquivar com o limite cheio é recusado
        putJson(token, "/api/accounts/" + second, account("Conta 2", true)).andExpect(status().isOk());
        postJson(token, "/api/accounts", account("Conta 3")).andExpect(status().isCreated());
        putJson(token, "/api/accounts/" + second, account("Conta 2", false)).andExpect(status().isPaymentRequired());

        postJson(token, "/api/goals", goal("Meta 1")).andExpect(status().isCreated());
        postJson(token, "/api/goals", goal("Meta 2")).andExpect(status().isCreated());
        postJson(token, "/api/goals", goal("Meta 3")).andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.limit").value("GOALS"));

        ask(token).andExpect(status().isOk());
        ask(token).andExpect(status().isOk());
        ask(token).andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.limit").value("ASSISTANT_QUESTIONS"));
        // apagar o histórico não zera o limite do mês
        deleteReq(token, "/api/assistant/messages");
        ask(token).andExpect(status().isPaymentRequired());

        getJson(token, "/api/billing/plan")
                .andExpect(jsonPath("$.usage.accounts.used").value(2))
                .andExpect(jsonPath("$.usage.goals.used").value(2))
                .andExpect(jsonPath("$.usage.assistantQuestions.used").value(2));
    }

    @Test
    void checkoutPaymentWebhookAndCancel() throws Exception {
        String token = registerUser();
        LocalDate today = PlanService.today();

        postJson(token, "/api/billing/checkout", checkout("MONTHLY", "111.111.111-11"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("CPF ou CNPJ inválido."));

        when(asaas.createCustomer(anyString(), anyString(), eq("52998224725"), anyString())).thenReturn("cus_1");
        when(asaas.createSubscription(eq("cus_1"), eq(BillingCycle.MONTHLY), eq(new BigDecimal("14.90")),
                eq(today), anyString(), anyString())).thenReturn("sub_1");
        when(asaas.subscriptionPayments("sub_1")).thenReturn(List.of(payment("PENDING", today)));

        postJson(token, "/api/billing/checkout", checkout("MONTHLY", CPF))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.invoiceUrl").value(INVOICE));
        getJson(token, "/api/billing/plan")
                .andExpect(jsonPath("$.plan").value("FREE"))
                .andExpect(jsonPath("$.subscription.status").value("PENDING"))
                .andExpect(jsonPath("$.subscription.pendingInvoiceUrl").value(INVOICE));

        // webhook sem o token certo é recusado
        mvc.perform(post("/api/billing/webhook/asaas").contentType(MediaType.APPLICATION_JSON)
                        .content(webhook("sub_1")))
                .andExpect(status().isUnauthorized());

        // pagamento confirmado (Pix) -> Premium por 1 mês
        when(asaas.subscriptionPayments("sub_1")).thenReturn(List.of(payment("RECEIVED", today)));
        mvc.perform(post("/api/billing/webhook/asaas").header("asaas-access-token", "token-do-webhook")
                        .contentType(MediaType.APPLICATION_JSON).content(webhook("sub_1")))
                .andExpect(status().isOk());

        getJson(token, "/api/billing/plan")
                .andExpect(jsonPath("$.plan").value("PREMIUM"))
                .andExpect(jsonPath("$.subscription.status").value("ACTIVE"))
                .andExpect(jsonPath("$.subscription.currentPeriodEnd").value(today.plusMonths(1).toString()))
                .andExpect(jsonPath("$.subscription.pendingInvoiceUrl").doesNotExist())
                .andExpect(jsonPath("$.usage.accounts.max").doesNotExist());

        // Premium não tem limite
        for (int i = 1; i <= 3; i++) {
            createAccount(token, "Premium " + i, "0");
        }
        postJson(token, "/api/billing/checkout", checkout("YEARLY", CPF)).andExpect(status().isConflict());

        // cancelar mantém o Premium até o fim do período pago
        postJson(token, "/api/billing/cancel", "{}").andExpect(status().isNoContent());
        verify(asaas).cancelSubscription("sub_1");
        getJson(token, "/api/billing/plan")
                .andExpect(jsonPath("$.plan").value("PREMIUM"))
                .andExpect(jsonPath("$.subscription.status").value("CANCELED"));
        postJson(token, "/api/billing/cancel", "{}").andExpect(status().isUnprocessableContent());
    }

    @Test
    void refundRemovesPremium() throws Exception {
        String token = registerUser();
        LocalDate today = PlanService.today();
        when(asaas.createCustomer(anyString(), anyString(), anyString(), anyString())).thenReturn("cus_2");
        when(asaas.createSubscription(anyString(), any(), any(), any(), anyString(), anyString())).thenReturn("sub_2");
        when(asaas.subscriptionPayments("sub_2")).thenReturn(List.of(payment("PENDING", today)));
        postJson(token, "/api/billing/checkout", checkout("YEARLY", CPF)).andExpect(status().isOk());

        when(asaas.subscriptionPayments("sub_2")).thenReturn(List.of(payment("REFUNDED", today)));
        mvc.perform(post("/api/billing/webhook/asaas").header("asaas-access-token", "token-do-webhook")
                .contentType(MediaType.APPLICATION_JSON).content(webhook("sub_2"))).andExpect(status().isOk());
        getJson(token, "/api/billing/plan").andExpect(jsonPath("$.plan").value("FREE"));
    }

    @Test
    void retryingCheckoutReplacesThePendingSubscription() throws Exception {
        String token = registerUser();
        LocalDate today = PlanService.today();
        when(asaas.createCustomer(anyString(), anyString(), anyString(), anyString())).thenReturn("cus_3");
        when(asaas.createSubscription(anyString(), eq(BillingCycle.MONTHLY), any(), any(), anyString(), anyString()))
                .thenReturn("sub_3a");
        when(asaas.createSubscription(anyString(), eq(BillingCycle.YEARLY), any(), any(), anyString(), anyString()))
                .thenReturn("sub_3b");
        when(asaas.subscriptionPayments(anyString())).thenReturn(List.of(payment("PENDING", today)));

        postJson(token, "/api/billing/checkout", checkout("MONTHLY", CPF)).andExpect(status().isOk());
        postJson(token, "/api/billing/checkout", checkout("YEARLY", CPF)).andExpect(status().isOk());
        verify(asaas).cancelSubscription("sub_3a");
        verify(asaas, never()).cancelSubscription("sub_3b");
        getJson(token, "/api/billing/plan").andExpect(jsonPath("$.subscription.cycle").value("YEARLY"));
    }

    @Test
    void cpfCnpjValidation() {
        org.assertj.core.api.Assertions.assertThat(CpfCnpj.isValid("529.982.247-25")).isTrue();
        org.assertj.core.api.Assertions.assertThat(CpfCnpj.isValid("11.222.333/0001-81")).isTrue();
        org.assertj.core.api.Assertions.assertThat(CpfCnpj.isValid("529.982.247-26")).isFalse();
        org.assertj.core.api.Assertions.assertThat(CpfCnpj.isValid("000.000.000-00")).isFalse();
        org.assertj.core.api.Assertions.assertThat(CpfCnpj.isValid("123")).isFalse();
    }

    // ---------- helpers ----------

    private static AsaasClient.Payment payment(String status, LocalDate dueDate) {
        return new AsaasClient.Payment("pay_" + status, status, dueDate, INVOICE, new BigDecimal("14.90"));
    }

    private ResultActions ask(String token) throws Exception {
        return postJson(token, "/api/assistant/chat", "{\"message\":\"Qual é o meu saldo?\"}");
    }

    private static String account(String name) {
        return """
                {"name":"%s","type":"CHECKING","initialBalance":0}""".formatted(name);
    }

    private static String account(String name, boolean archived) {
        return """
                {"name":"%s","type":"CHECKING","initialBalance":0,"archived":%s}""".formatted(name, archived);
    }

    private static String goal(String name) {
        return """
                {"name":"%s","targetAmount":1000}""".formatted(name);
    }

    private static String checkout(String cycle, String cpf) {
        return """
                {"cycle":"%s","cpfCnpj":"%s"}""".formatted(cycle, cpf);
    }

    private static String webhook(String subscriptionId) {
        return """
                {"id":"evt_1","event":"PAYMENT_RECEIVED","payment":{"id":"pay_1","subscription":"%s"}}"""
                .formatted(subscriptionId);
    }
}
