package com.devfalco.nummia.investment.fundamentals;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Fundo imobiliário, pelos informes mensal e trimestral da CVM. Percentuais de 0 a 100; o que o fundo
 * não informou, ou informou de um jeito que não fecha, fica null.
 *
 * @param unitValue       valor patrimonial da cota
 * @param dividendYield12 soma dos rendimentos mensais (%) informados pelo fundo em 12 meses
 * @param investors       público-alvo, como o fundo informa (INVESTIDORES EM GERAL...)
 * @param term            Determinado ou Indeterminado
 * @param administrationFee12 taxa de administração paga em 12 meses, em % do patrimônio
 * @param lastIncome      rendimento por cota do último informe
 */
public record FundData(
        String name,
        String segment,
        String management,
        String administrator,
        LocalDate startDate,
        LocalDate referenceDate,
        BigDecimal netAssets,
        BigDecimal units,
        BigDecimal unitValue,
        Integer holders,
        BigDecimal dividendYield12,
        List<MonthValue> unitValueHistory,
        List<Slice> composition,
        Properties properties,
        String cnpj,
        String investors,
        String term,
        LocalDate termEnd,
        BigDecimal administrationFee12,
        MonthValue lastIncome
) {
    public enum AssetKind { PROPERTIES, CREDIT, FUNDS, CASH, OTHER }

    /** Tijolo, papel, fundo de fundos ou híbrido. */
    public enum Type { BRICK, PAPER, FUNDS, HYBRID }

    private static final double MAIN_SHARE = 2.0 / 3;
    /** Com quase tudo em caixa, ainda não dá para dizer no que o fundo investe. */
    private static final double MIN_INVESTED = 10;

    /** O que passa de dois terços do que o fundo investe, fora o caixa (a mesma conta da tela do ativo). */
    public Type mainType() {
        if (composition == null || composition.isEmpty()) return null;
        Map<AssetKind, Double> share = composition.stream()
                .collect(Collectors.toMap(Slice::kind, s -> s.percent().doubleValue(), Double::sum));
        double invested = 100 - share.getOrDefault(AssetKind.CASH, 0.0);
        if (invested < MIN_INVESTED) return null;
        if (share.getOrDefault(AssetKind.PROPERTIES, 0.0) / invested >= MAIN_SHARE) return Type.BRICK;
        if (share.getOrDefault(AssetKind.CREDIT, 0.0) / invested >= MAIN_SHARE) return Type.PAPER;
        if (share.getOrDefault(AssetKind.FUNDS, 0.0) / invested >= MAIN_SHARE) return Type.FUNDS;
        return Type.HYBRID;
    }

    /** @param month AAAA-MM */
    public record MonthValue(String month, BigDecimal value) {
    }

    public record Slice(AssetKind kind, BigDecimal percent) {
    }

    /**
     * Imóveis prontos para alugar.
     *
     * @param vacancy vacância física, ponderada pela área
     * @param largest os que mais pesam na receita do fundo
     */
    public record Properties(LocalDate referenceDate, int count, BigDecimal vacancy, List<Property> largest) {
    }

    public record Property(String name, BigDecimal revenuePercent) {
    }
}
