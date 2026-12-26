package com.devfalco.nummia.investment.dto;

import com.devfalco.nummia.investment.AssetClass;

import java.math.BigDecimal;
import java.util.List;

/**
 * Como a carteira está dividida e a divisão que a pessoa escolheu.
 *
 * @param total         soma dos saldos
 * @param profit        rendimento dos investimentos com valor aplicado conhecido
 * @param profitPercent rendimento sobre o aplicado, em % (null se nada aplicado é conhecido)
 * @param hasTarget     a pessoa escolheu uma divisão
 * @param shares        classes da carteira e da divisão, da maior para a menor
 * @param largest       maior investimento fora da renda fixa (null se não há)
 */
public record InvestmentAllocation(
        BigDecimal total,
        BigDecimal profit,
        BigDecimal profitPercent,
        boolean hasTarget,
        List<Share> shares,
        Holding largest
) {
    /** @param targetPercent quanto a pessoa quer nesta classe (0 se ficou fora; null sem divisão escolhida) */
    public record Share(AssetClass assetClass, BigDecimal balance, BigDecimal percent, BigDecimal targetPercent) {
    }

    public record Holding(String name, BigDecimal percent) {
    }
}
