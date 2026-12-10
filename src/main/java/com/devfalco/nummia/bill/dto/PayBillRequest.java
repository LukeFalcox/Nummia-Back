package com.devfalco.nummia.bill.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Pagamento (ou recebimento): vira uma movimentação na conta escolhida. Valor e data opcionais. */
public record PayBillRequest(
        @NotNull UUID accountId,
        LocalDate date,
        @DecimalMin(value = "0.01", message = "O valor deve ser maior que zero")
        @Digits(integer = 13, fraction = 2) BigDecimal amount
) {
}
