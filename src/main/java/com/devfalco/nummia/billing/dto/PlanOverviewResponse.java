package com.devfalco.nummia.billing.dto;

import com.devfalco.nummia.billing.BillingCycle;
import com.devfalco.nummia.billing.Plan;
import com.devfalco.nummia.billing.PremiumSource;
import com.devfalco.nummia.billing.SubscriptionStatus;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Plano atual, assinatura, uso dos limites e preços.
 *
 * @param premiumSource  de onde vem o Premium (null no plano Grátis)
 * @param trialEndsOn    último dia do teste grátis, mesmo que já tenha passado (null = nunca teve)
 * @param billingEnabled false quando a cobrança não está configurada (sem chave do Asaas)
 */
public record PlanOverviewResponse(Plan plan, PremiumSource premiumSource, LocalDate trialEndsOn,
                                   SubscriptionInfo subscription, Usage usage, Prices prices,
                                   FreeLimits freeLimits, boolean billingEnabled) {

    /** Limites do plano Grátis (para a tabela de comparação). */
    public record FreeLimits(int accounts, int goals, int assistantQuestions, int imports) {
    }

    /**
     * @param currentPeriodEnd   último dia já pago (o Premium vale até esta data)
     * @param pendingInvoiceUrl  fatura em aberto no Asaas, para pagar com Pix, boleto ou cartão
     */
    public record SubscriptionInfo(SubscriptionStatus status, BillingCycle cycle, LocalDate currentPeriodEnd,
                                   String pendingInvoiceUrl) {
    }

    public record Usage(LimitUsage accounts, LimitUsage goals, LimitUsage assistantQuestions, LimitUsage imports) {
    }

    /** {@code max} nulo = ilimitado. */
    public record LimitUsage(long used, Integer max) {
    }

    public record Prices(BigDecimal monthly, BigDecimal yearly) {
    }
}
