package com.devfalco.nummia.investment;

import com.devfalco.nummia.investment.dto.InvestmentIncomeResponse.AssetForecast;
import com.devfalco.nummia.investment.dto.InvestmentIncomeResponse.MonthForecast;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Estimativa dos proventos dos próximos meses, só com o que cada ativo já pagou por cota:
 * <ul>
 *   <li>quem paga quase todo mês (FIIs) repete o valor do meio dos três últimos pagamentos;
 *       um fundo comprado há pouco entra já no primeiro "rendimento";</li>
 *   <li>os outros (ações) repetem o que pagaram no mesmo mês do ano anterior.</li>
 * </ul>
 * O valor por cota é multiplicado pela quantidade de hoje; ativo vendido não entra.
 */
final class IncomeForecast {

    static final int MONTHS = 6;
    /** Com a última movimentação mais velha que isso, a carteira pode ter mudado demais para estimar. */
    static final int MAX_AGE_MONTHS = 3;
    /** Parte dos meses com pagamento que basta para dizer que o ativo paga todo mês. */
    private static final double MONTHLY_SHARE = 0.8;
    /** Mudam o número de cotas: o valor por cota de antes não vale para a quantidade de hoje. */
    private static final Set<String> UNIT_CHANGES = Set.of("desdobro", "grupamento", "incorporacao");

    private IncomeForecast() {
    }

    /**
     * @param rows       movimentações em ordem de data
     * @param quantities quantidade de hoje por código de negociação
     * @return os próximos meses, ou vazio se não há base para estimar
     */
    static List<MonthForecast> of(List<InvestmentMovement> rows, Map<String, BigDecimal> quantities, YearMonth today) {
        if (rows.isEmpty()) return List.of();
        YearMonth last = YearMonth.from(rows.getLast().getDate());
        if (last.isBefore(today.minusMonths(MAX_AGE_MONTHS))) return List.of();
        YearMonth start = last.isBefore(today) ? today : last.plusMonths(1);

        List<List<AssetForecast>> months = new ArrayList<>();
        for (int i = 0; i < MONTHS; i++) months.add(new ArrayList<>());
        Set<String> funds = funds(rows);
        perUnit(rows).forEach((ticker, paid) -> {
            BigDecimal quantity = quantities.getOrDefault(ticker, BigDecimal.ZERO);
            BigDecimal monthly = monthlyValue(paid, last, funds.contains(ticker) ? 1 : 3);
            for (int i = 0; i < MONTHS; i++) {
                BigDecimal unit = monthly != null ? monthly : paid.get(start.plusMonths(i).minusYears(1));
                if (unit == null) continue;
                BigDecimal amount = unit.multiply(quantity).setScale(2, RoundingMode.HALF_UP);
                if (amount.signum() > 0) months.get(i).add(new AssetForecast(ticker, amount));
            }
        });
        if (months.stream().allMatch(List::isEmpty)) return List.of();

        List<MonthForecast> out = new ArrayList<>();
        for (int i = 0; i < MONTHS; i++) {
            List<AssetForecast> assets = months.get(i);
            assets.sort(Comparator.comparing(AssetForecast::amount).reversed().thenComparing(AssetForecast::ticker));
            out.add(new MonthForecast(start.plusMonths(i).toString(),
                    assets.stream().map(AssetForecast::amount).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add), assets));
        }
        return out;
    }

    /** Provento por cota de cada mês, por ativo. */
    private static Map<String, TreeMap<YearMonth, BigDecimal>> perUnit(List<InvestmentMovement> rows) {
        Map<String, TreeMap<YearMonth, BigDecimal>> out = new HashMap<>();
        for (InvestmentMovement m : rows) {
            if (m.getTicker() == null) continue;
            if (UNIT_CHANGES.contains(m.getKind())) out.remove(m.getTicker());
            if (!PortfolioLedger.isIncome(m) || m.getQuantity() == null || m.getQuantity().signum() <= 0) continue;
            out.computeIfAbsent(m.getTicker(), t -> new TreeMap<>()).merge(YearMonth.from(m.getDate()),
                    PortfolioLedger.incomeAmount(m).divide(m.getQuantity(), MathContext.DECIMAL64), BigDecimal::add);
        }
        out.values().forEach(paid -> paid.values().removeIf(v -> v.signum() <= 0)); // estornado por inteiro
        return out;
    }

    /** Fundos: código final 11 e pagamento do tipo "rendimento" (units, como TAEE11, pagam dividendo). */
    private static Set<String> funds(List<InvestmentMovement> rows) {
        return rows.stream()
                .filter(m -> m.getTicker() != null && m.getTicker().endsWith("11") && m.getKind().equals("rendimento"))
                .map(InvestmentMovement::getTicker).collect(Collectors.toSet());
    }

    /** Valor por cota de quem paga todo mês, ou null se o ativo não é assim. */
    private static BigDecimal monthlyValue(TreeMap<YearMonth, BigDecimal> paid, YearMonth last, int minPayments) {
        var recent = paid.tailMap(last.minusMonths(11), true);
        // O mês da planilha pode estar no meio: aceita que o último pagamento seja do mês anterior.
        if (recent.size() < minPayments || recent.lastKey().isBefore(last.minusMonths(1))) return null;
        long span = ChronoUnit.MONTHS.between(recent.firstKey(), recent.lastKey()) + 1;
        if (recent.size() < span * MONTHLY_SHARE) return null;
        List<BigDecimal> values = new ArrayList<>(recent.values());
        List<BigDecimal> latest = values.subList(Math.max(0, values.size() - 3), values.size()).stream().sorted().toList();
        return latest.get((latest.size() - 1) / 2); // com dois, o menor
    }
}
