package com.devfalco.nummia.bill.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Pagamento (ou recebimento): vira uma movimentação na conta escolhida. Valor e data opcionais.
 *
 * @param transactionId movimentação que já existe e é este pagamento: nada novo é criado, e valem a
 *                      conta, a data e o valor dela
 */
public record PayBillRequest(
        @NotNull UUID accountId,
        LocalDate date,
        @DecimalMin(value = "0.01", message = "O valor deve ser maior que zero")
        @Digits(integer = 13, fraction = 2) BigDecimal amount,
        UUID transactionId
) {
}
