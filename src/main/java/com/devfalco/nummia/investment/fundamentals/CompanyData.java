package com.devfalco.nummia.investment.fundamentals;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Empresa listada, pelos balanços (ITR e DFP) da CVM. O que não dá para calcular com segurança fica null.
 *
 * @param netIncome12        lucro dos sócios da empresa nos últimos 12 meses
 * @param earningsPerShare   lucro de 12 meses por ação (ou por unit)
 * @param bookValuePerShare  patrimônio líquido por ação (ou por unit)
 * @param sharesPerUnit      quantas ações há em cada unit (1 para ação comum)
 * @param dividendsPerShare12 dividendos e JCP pagos em 12 meses por ação (ou por unit), do fluxo de caixa
 */
public record CompanyData(
        String name,
        String sector,
        LocalDate referenceDate,
        BigDecimal netIncome12,
        BigDecimal revenue12,
        BigDecimal equity,
        BigDecimal returnOnEquity,
        BigDecimal netMargin,
        BigDecimal earningsPerShare,
        BigDecimal bookValuePerShare,
        int sharesPerUnit,
        BigDecimal dividendsPerShare12
) {
}
