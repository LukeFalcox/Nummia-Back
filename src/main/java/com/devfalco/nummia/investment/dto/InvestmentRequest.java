package com.devfalco.nummia.investment.dto;

import com.devfalco.nummia.investment.InvestmentType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Investimento lançado à mão.
 *
 * @param balance  saldo atual; pode faltar em criptomoeda com código e quantidade (vem da cotação)
 * @param quantity quantas unidades a pessoa tem (ex.: 0,015 BTC)
 */
public record InvestmentRequest(
        @NotBlank @Size(max = 200) String name,
        @NotNull InvestmentType type,
        @Size(max = 40) String subtype,
        @Size(max = 120) String institution,
        @Size(max = 40) String code,
        @DecimalMin("0.00") BigDecimal balance,
        @DecimalMin("0.00") BigDecimal investedAmount,
        @DecimalMin(value = "0", inclusive = false) @Digits(integer = 12, fraction = 8) BigDecimal quantity,
        BigDecimal annualRate,
        @Size(max = 20) String rateType,
        LocalDate dueDate,
        @Size(max = 300) String note
) {
}
