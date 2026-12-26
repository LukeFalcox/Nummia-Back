package com.devfalco.nummia.investment.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Proventos (dividendos, JCP, rendimentos e juros) e preço médio, da planilha de Movimentação da B3.
 *
 * @param from           data da primeira movimentação importada (null se nada foi importado)
 * @param to             data da última; os períodos abaixo terminam nela
 * @param monthlyAverage média por mês dos últimos 12 meses (ou do período importado, se for menor)
 * @param last12Months   total dos últimos 12 meses
 * @param months         total de cada um dos últimos 12 meses do calendário, do mais antigo ao mais novo
 * @param forecast       estimativa dos próximos meses (vazia se não há base ou se a planilha está velha)
 */
public record InvestmentIncomeResponse(
        LocalDate from,
        LocalDate to,
        BigDecimal monthlyAverage,
        BigDecimal last12Months,
        List<MonthIncome> months,
        List<AssetIncome> assets,
        List<MonthForecast> forecast
) {
    public record MonthIncome(String month, BigDecimal amount) {
    }

    /** @param assets quanto cada ativo deve pagar no mês, do maior para o menor */
    public record MonthForecast(String month, BigDecimal amount, List<AssetForecast> assets) {
    }

    public record AssetForecast(String ticker, BigDecimal amount) {
    }

    /**
     * @param quantity     quanto a planilha mostra em carteira (zero se já foi vendido)
     * @param averagePrice null quando não dá para saber (posição zerada ou histórico incompleto)
     * @param incomplete   a planilha não basta para o preço médio ou não bate com a de Posição
     */
    public record AssetIncome(String name, String ticker, BigDecimal quantity, BigDecimal averagePrice,
                              boolean incomplete, BigDecimal last12Months, BigDecimal total) {
    }
}
