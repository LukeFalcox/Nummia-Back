package com.devfalco.nummia.billing;

import java.time.LocalDate;

/** Periodicidade da assinatura (mesmos nomes do Asaas). */
public enum BillingCycle {
    MONTHLY, YEARLY;

    /** Até quando um pagamento com vencimento em {@code dueDate} cobre o acesso. */
    public LocalDate periodEnd(LocalDate dueDate) {
        return this == MONTHLY ? dueDate.plusMonths(1) : dueDate.plusYears(1);
    }
}
