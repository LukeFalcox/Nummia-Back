package com.devfalco.nummia.bill.dto;

import com.devfalco.nummia.transaction.Transaction;
import com.devfalco.nummia.transaction.dto.TransactionResponse;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Movimentação que já existe e pode ser o pagamento de uma conta.
 *
 * @param likely mesmo valor e descrição parecida; sem os dois, a pessoa precisa dizer se é este
 */
public record BillMatchResponse(UUID id, String description, BigDecimal amount, LocalDate date,
                                TransactionResponse.Ref account, boolean likely) {

    public static BillMatchResponse from(Transaction t, boolean likely) {
        return new BillMatchResponse(t.getId(), t.getDescription(), t.getAmount(), t.getDate(),
                new TransactionResponse.Ref(t.getAccount().getId(), t.getAccount().getName()),
                likely);
    }
}
