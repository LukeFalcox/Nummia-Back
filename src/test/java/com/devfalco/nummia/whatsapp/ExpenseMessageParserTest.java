package com.devfalco.nummia.whatsapp;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class ExpenseMessageParserTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 1, 10);

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "mercado 87                    | Mercado          | 87      | 2026-01-10",
            "87 mercado                    | Mercado          | 87      | 2026-01-10",
            "Mercado R$ 87,50              | Mercado          | 87.50   | 2026-01-10",
            "mercado r$87.5                | Mercado          | 87.5    | 2026-01-10",
            "mercado 87 reais              | Mercado          | 87      | 2026-01-10",
            "mercado 87reais               | Mercado          | 87      | 2026-01-10",
            "gastei 32,50 no uber ontem    | Uber             | 32.50   | 2026-01-09",
            "paguei 1.500 de aluguel       | Aluguel          | 1500    | 2026-01-10",
            "notebook 3.499,90             | Notebook         | 3499.90 | 2026-01-10",
            "farmácia são joão 40 28/12    | Farmácia são joão | 40     | 2025-12-28",
            "99 taxi 25                    | 99 taxi          | 25      | 2026-01-10",
            "80 2 pizzas                   | 2 pizzas         | 80      | 2026-01-10",
            "2 pizzas 79,90 com refri      | 2 pizzas com refri | 79.90 | 2026-01-10",
            "-50 padaria                   | Padaria          | 50      | 2026-01-10",
    })
    void readsExpenses(String text, String description, BigDecimal amount, LocalDate date) {
        var entry = ExpenseMessageParser.parse(text, TODAY).orElseThrow();
        assertThat(entry.income()).isFalse();
        assertThat(entry.description()).isEqualTo(description);
        assertThat(entry.amount()).isEqualByComparingTo(amount);
        assertThat(entry.date()).isEqualTo(date);
    }

    @ParameterizedTest
    @ValueSource(strings = {"recebi 500 freela", "+500 freela", "+ 500 de freela"})
    void readsIncome(String text) {
        var entry = ExpenseMessageParser.parse(text, TODAY).orElseThrow();
        assertThat(entry.income()).isTrue();
        assertThat(entry.description()).isEqualTo("Freela");
        assertThat(entry.amount()).isEqualByComparingTo("500");
    }

    @Test
    void amountAloneHasNoDescription() {
        assertThat(ExpenseMessageParser.parse("87", TODAY).orElseThrow().description()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"mercado", "mercado 0", "mercado 99999999999", "ontem", "obrigado!", "pix 12345678901234567890"})
    void rejectsWithoutValidAmount(String text) {
        assertThat(ExpenseMessageParser.parse(text, TODAY)).isEmpty();
    }

    @Test
    void detectsInstallments() {
        assertThat(ExpenseMessageParser.hasInstallments("tênis 300 em 3x")).isTrue();
        assertThat(ExpenseMessageParser.hasInstallments("tênis 300 10 vezes")).isTrue();
        assertThat(ExpenseMessageParser.hasInstallments("xbox 300")).isFalse();
    }

    @Test
    void findsAccountNameAtTheEnd() {
        assertThat(ExpenseMessageParser.trailingNameWords("Mercado no nubank", "Nubank")).isEqualTo(1);
        assertThat(ExpenseMessageParser.dropTrailingWords("Mercado no nubank", 1)).isEqualTo("Mercado");
        assertThat(ExpenseMessageParser.trailingNameWords("Mercado itau credito", "Itaú Crédito")).isEqualTo(2);
        assertThat(ExpenseMessageParser.trailingNameWords("Nubank", "Nubank")).isZero();
    }
}
