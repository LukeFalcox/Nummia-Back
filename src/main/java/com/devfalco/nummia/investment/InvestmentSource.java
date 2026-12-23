package com.devfalco.nummia.investment;

public enum InvestmentSource {
    /** Lançado pelo usuário. */
    MANUAL,
    /** Trazido de uma conexão do Open Finance; só a sincronização altera. */
    OPEN_FINANCE,
    /** Importado do arquivo de posição da Área do Investidor da B3; cada importação substitui a anterior. */
    B3
}
