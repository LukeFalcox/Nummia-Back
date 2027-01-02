package com.devfalco.nummia.analysis.dto;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

/** Resumo financeiro calculado pelo Back-End (base para dashboard e assistente de IA). */
public record FinancialSummary(
        YearMonth month,
        BigDecimal totalBalance,
        BigDecimal income,
        BigDecimal expense,
        BigDecimal result,
        /* Percentual da receita que foi poupado no mês. */
        BigDecimal savingsRate,
        List<CategoryShare> expensesByCategory,
        List<CategoryShare> incomesByCategory,
        /* Dinheiro da própria pessoa que saiu (aplicado, enviado para outra conta sua) e que voltou,
           mais a receita de investimentos; não entra nas receitas nem nas despesas. */
        BigDecimal ownMoneyOut,
        BigDecimal ownMoneyIn,
        /* As duas partes do totalBalance. cardsBalance: negativo = a pagar; nulo = sem cartão. */
        BigDecimal accountsBalance,
        BigDecimal cardsBalance
) {
}
