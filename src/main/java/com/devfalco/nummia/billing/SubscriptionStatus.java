package com.devfalco.nummia.billing;

public enum SubscriptionStatus {
    /** Assinatura criada, aguardando o primeiro pagamento. */
    PENDING,
    /** Pagamento em dia. */
    ACTIVE,
    /** Cobrança vencida e não paga (o acesso vale até o fim do período já pago). */
    OVERDUE,
    /** Cancelada pelo usuário (o acesso vale até o fim do período já pago). */
    CANCELED
}
