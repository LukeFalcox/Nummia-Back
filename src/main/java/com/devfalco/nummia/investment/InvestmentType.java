package com.devfalco.nummia.investment;

/**
 * Classe do investimento. As seis primeiras são as do Open Finance (Pluggy); {@code CRYPTO} e
 * {@code OTHER} existem só para lançamentos manuais.
 */
public enum InvestmentType {
    /** Renda fixa: CDB, LCI, LCA, Tesouro, debêntures, poupança... */
    FIXED_INCOME,
    /** Previdência: PGBL, VGBL. */
    SECURITY,
    /** Fundos de investimento. */
    MUTUAL_FUND,
    /** Renda variável: ações, BDRs, FIIs, opções. */
    EQUITY,
    ETF,
    /** Certificado de operações estruturadas. */
    COE,
    CRYPTO,
    OTHER;

    /** Converte o tipo da Pluggy; desconhecido vira {@link #OTHER}. */
    public static InvestmentType fromPluggy(String type) {
        if (type == null) return OTHER;
        try {
            return valueOf(type);
        } catch (IllegalArgumentException e) {
            return OTHER;
        }
    }
}
