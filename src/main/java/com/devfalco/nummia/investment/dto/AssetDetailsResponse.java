package com.devfalco.nummia.investment.dto;

import com.devfalco.nummia.investment.AssetClass;
import com.devfalco.nummia.investment.StockQuoteClient;
import com.devfalco.nummia.investment.fundamentals.CompanyData;
import com.devfalco.nummia.investment.fundamentals.FundData;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Um investimento da carteira com os dados públicos do ativo. O que não se aplica ou não dá para
 * calcular com segurança vem null.
 *
 * @param ticker            código de negociação (null em renda fixa, Tesouro...)
 * @param price             saldo dividido pela quantidade
 * @param quote             última cotação da bolsa, com atraso; sem ela, as contas usam {@code price}
 * @param dataPending       os dados públicos ainda não foram baixados pela primeira vez
 * @param eventAfterReport  houve desdobro, grupamento ou bonificação depois do informe: o valor por
 *                          cota ou ação publicado não vale mais, e P/VP e P/L ficam de fora
 */
public record AssetDetailsResponse(
        InvestmentResponse investment,
        AssetClass assetClass,
        String ticker,
        BigDecimal price,
        BigDecimal priceToBook,
        BigDecimal priceToEarnings,
        DividendYield dividendYield,
        boolean eventAfterReport,
        FundData fund,
        CompanyData company,
        List<Payment> payments,
        BigDecimal receivedLast12Months,
        StockQuoteClient.Quote quote,
        boolean dataPending
) {
    public enum YieldSource {
        /** O que o ativo pagou por cota em 12 meses, da Movimentação da B3, sobre o preço de hoje. */
        MOVEMENTS,
        /** Soma dos rendimentos mensais informados pelo fundo à CVM. */
        CVM,
        /** Dividendos e JCP do fluxo de caixa da empresa em 12 meses, por ação, sobre o preço de hoje. */
        COMPANY
    }

    public record DividendYield(BigDecimal percent, YieldSource source) {
    }

    /** @param kind como a B3 chama: rendimento, dividendo, juros sobre capital proprio... */
    public record Payment(LocalDate date, String kind, BigDecimal perUnit, BigDecimal amount) {
    }
}
