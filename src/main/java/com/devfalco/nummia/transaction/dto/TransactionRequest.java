package com.devfalco.nummia.transaction.dto;

import com.devfalco.nummia.transaction.TransactionType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record TransactionRequest(
        @NotNull TransactionType type,
        @NotNull @DecimalMin(value = "0.01", message = "O valor deve ser maior que zero")
        @Digits(integer = 13, fraction = 2) BigDecimal amount,
        @NotBlank @Size(max = 160) String description,
        @NotNull LocalDate date,
        @NotNull UUID accountId,
        UUID destinationAccountId,
        UUID categoryId,
        @Size(max = 500) String notes,
        Boolean recurring,
        /** Só na criação de despesas: divide o valor total em parcelas mensais (2 a 48). */
        @jakarta.validation.constraints.Min(value = 1, message = "Parcelas devem ser de 1 a 48")
        @jakarta.validation.constraints.Max(value = 48, message = "Parcelas devem ser de 1 a 48") Integer installments,
        /** De quem é: id da pessoa ou SHARED (da casa). Ausente: quem lança; ao editar, não muda. */
        String person,
        /** Só mudou de lugar: não conta como receita nem despesa. Ausente ao editar: não muda. */
        Boolean ownMoney
) {
}
