package com.devfalco.nummia.investment;

import com.devfalco.nummia.investment.dto.InvestmentIncomeResponse.AssetForecast;
import com.devfalco.nummia.investment.dto.InvestmentIncomeResponse.MonthForecast;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Dados fictícios. */
class IncomeForecastTest {

    private static final YearMonth TODAY = YearMonth.of(2026, 12);

    private final List<InvestmentMovement> rows = new ArrayList<>();

    private void add(String date, String kind, String ticker, String quantity, String amount) {
        InvestmentMovement m = new InvestmentMovement();
        m.setDate(LocalDate.parse(date));
        m.setCredit(true);
        m.setKind(kind);
        m.setTicker(ticker);
        m.setProduct(ticker);
        m.setQuantity(quantity == null ? null : new BigDecimal(quantity));
        m.setAmount(amount == null ? null : new BigDecimal(amount));
        rows.add(m);
    }

    private void paysMonthly(String ticker, YearMonth from, YearMonth to, String quantity, String amount) {
        for (YearMonth m = from; !m.isAfter(to); m = m.plusMonths(1)) {
            add(m.atDay(15).toString(), "rendimento", ticker, quantity, amount);
        }
    }

    private List<MonthForecast> forecast(Map<String, String> quantities, YearMonth today) {
        rows.sort(Comparator.comparing(InvestmentMovement::getDate));
        Map<String, BigDecimal> q = new java.util.HashMap<>();
        quantities.forEach((k, v) -> q.put(k, new BigDecimal(v)));
        return IncomeForecast.of(rows, q, today);
    }

    private static List<String> amounts(List<MonthForecast> months) {
        return months.stream().map(m -> m.month() + " " + m.amount()).toList();
    }

    @Test
    void monthlyPayerRepeatsTheUsualValueForTheQuantityOfToday() {
        paysMonthly("ABCD11", YearMonth.of(2026, 1), YearMonth.of(2026, 10), "10", "10");
        add("2026-11-15", "rendimento", "ABCD11", "20", "60"); // extra de um mês só não vira regra
        add("2026-12-15", "rendimento", "ABCD11", "20", "20");
        assertThat(amounts(forecast(Map.of("ABCD11", "30"), TODAY))).containsExactly("2027-01 30.00", "2027-02 30.00",
                "2027-03 30.00", "2027-04 30.00", "2027-05 30.00", "2027-06 30.00");
    }

    @Test
    void otherAssetsRepeatTheSameMonthOfLastYear() {
        add("2026-03-10", "dividendo", "WXYZ3", "100", "50");
        add("2026-03-20", "juros sobre capital proprio", "WXYZ3", "100", "30");
        add("2026-09-10", "dividendo", "WXYZ3", "100", "40");
        add("2026-12-10", "compra", "WXYZ3", "100", "1000");
        List<MonthForecast> months = forecast(Map.of("WXYZ3", "200"), TODAY);
        assertThat(amounts(months)).containsExactly("2027-01 0.00", "2027-02 0.00", "2027-03 160.00", "2027-04 0.00",
                "2027-05 0.00", "2027-06 0.00");
        assertThat(months.get(2).assets()).containsExactly(new AssetForecast("WXYZ3", new BigDecimal("160.00")));
    }

    @Test
    void aFundBoughtRecentlyCountsFromTheFirstPaymentButAStockDoesNot() {
        add("2026-12-15", "rendimento", "NOVO11", "10", "9");
        add("2026-12-15", "dividendo", "UNIT11", "10", "50");
        add("2026-12-15", "dividendo", "WXYZ3", "10", "50");
        assertThat(amounts(forecast(Map.of("NOVO11", "10", "UNIT11", "10", "WXYZ3", "10"), TODAY)))
                .startsWith("2027-01 9.00").endsWith("2027-06 9.00");
    }

    @Test
    void soldAssetsAndPaymentsBeforeASplitAreLeftOut() {
        paysMonthly("SOLD11", YearMonth.of(2026, 1), TODAY, "10", "10");
        add("2026-03-10", "dividendo", "SPLT3", "10", "50");
        add("2026-04-10", "desdobro", "SPLT3", "90", null);
        add("2026-05-10", "dividendo", "SPLT3", "100", "60");
        List<MonthForecast> months = forecast(Map.of("SPLT3", "100", "SOLD11", "0"), TODAY);
        assertThat(amounts(months)).contains("2027-03 0.00", "2027-05 60.00");
        assertThat(months).allSatisfy(m -> assertThat(m.assets()).noneMatch(a -> a.ticker().equals("SOLD11")));
    }

    @Test
    void startsInTheCurrentMonthWhenTheFileIsOlderAndStopsWhenItIsTooOld() {
        paysMonthly("ABCD11", YearMonth.of(2026, 1), YearMonth.of(2026, 10), "10", "10");
        assertThat(forecast(Map.of("ABCD11", "10"), TODAY).getFirst().month()).isEqualTo("2026-12");
        assertThat(forecast(Map.of("ABCD11", "10"), YearMonth.of(2027, 2))).isEmpty();
        rows.clear();
        assertThat(forecast(Map.of(), TODAY)).isEmpty();
    }
}
