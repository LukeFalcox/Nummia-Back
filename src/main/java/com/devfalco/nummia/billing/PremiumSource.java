package com.devfalco.nummia.billing;

/** De onde vem o Premium do usuário. */
public enum PremiumSource {
    /** Assinatura paga (ou cancelada, ainda dentro do período pago). */
    SUBSCRIPTION,
    /** Cortesia sem data para acabar, registrada à mão no banco. */
    LIFETIME,
    /** Participa da conta família de alguém que é Premium. */
    FAMILY,
    /** Teste grátis. */
    TRIAL
}
