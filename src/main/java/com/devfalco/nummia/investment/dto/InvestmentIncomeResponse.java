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
 * @param history        investido e proventos acumulados no fim de cada mês, desde a primeira movimentação
 */
public record InvestmentIncomeResponse(
        LocalDate from,
        LocalDate to,
        BigDecimal monthlyAverage,
        BigDecimal last12Months,
        List<MonthIncome> months,
        List<AssetIncome> assets,
        List<MonthForecast> forecast,
        History history
) {
    public record MonthIncome(String month, BigDecimal amount) {
    }

    /**
     * Só ativos negociados em bolsa, os únicos com custo conhecido.
     *
     * @param excluded ativos fora das contas, porque a planilha não mostra todo o histórico deles
     */
    public record History(List<MonthHistory> months, List<String> excluded) {
    }

    /**
     * @param invested custo do que estava em carteira no fim do mês (uma venda diminui)
     * @param income   soma dos proventos recebidos até o fim do mês
     */
    public record MonthHistory(String month, BigDecimal invested, BigDecimal income) {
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
