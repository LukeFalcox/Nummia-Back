package com.devfalco.nummia.investment.dto;

import com.devfalco.nummia.investment.InvestmentType;

import java.math.BigDecimal;
import java.util.List;

/**
 * Totais da carteira.
 *
 * @param totalBalance  soma dos saldos
 * @param totalInvested soma do aplicado, só dos investimentos em que ele é conhecido
 * @param profit        rendimento desses mesmos investimentos (saldo - aplicado)
 * @param profitPercent rendimento sobre o aplicado, em % (null se nada aplicado é conhecido)
 */
public record InvestmentSummaryResponse(
        BigDecimal totalBalance,
        BigDecimal totalInvested,
        BigDecimal profit,
        BigDecimal profitPercent,
        int count,
        List<TypeShare> byType
) {
    /** Quanto cada classe representa da carteira (percent de 0 a 100). */
    public record TypeShare(InvestmentType type, BigDecimal balance, BigDecimal percent, int count) {
    }
}
