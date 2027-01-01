package com.devfalco.nummia.goal.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

/** O mês inteiro: o que não vier aqui é apagado. */
public record ContributionPlanRequest(
        @NotNull @DecimalMin("0.00") @Digits(integer = 13, fraction = 2) BigDecimal totalAmount,
        @Size(max = 500) String note,
        @NotNull @Size(max = 30) List<@NotNull @Valid Item> items
) {
    public record Item(
            /* Pode ficar em branco enquanto a pessoa preenche. */
            @NotNull @Size(max = 80) String name,
            @NotNull @DecimalMin("0.00") @Digits(integer = 13, fraction = 2) BigDecimal amount,
            @DecimalMin("0.00") @DecimalMax("100.00") @Digits(integer = 3, fraction = 2) BigDecimal annualRate,
            /* Ausente enquanto não investiu. */
            @DecimalMin("0.00") @Digits(integer = 13, fraction = 2) BigDecimal investedAmount
    ) {
    }
}
