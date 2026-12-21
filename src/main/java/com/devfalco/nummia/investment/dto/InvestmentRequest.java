package com.devfalco.nummia.investment.dto;

import com.devfalco.nummia.investment.InvestmentType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Investimento lançado à mão. */
public record InvestmentRequest(
        @NotBlank @Size(max = 200) String name,
        @NotNull InvestmentType type,
        @Size(max = 40) String subtype,
        @Size(max = 120) String institution,
        @Size(max = 40) String code,
        @NotNull @DecimalMin("0.00") BigDecimal balance,
        @DecimalMin("0.00") BigDecimal investedAmount,
        BigDecimal annualRate,
        @Size(max = 20) String rateType,
        LocalDate dueDate,
        @Size(max = 300) String note
) {
}
