package com.devfalco.nummia.investment;

public enum InvestmentSource {
    /** Lançado pelo usuário. */
    MANUAL,
    /** Trazido de uma conexão do Open Finance; só a sincronização altera. */
    OPEN_FINANCE
}
