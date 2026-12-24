package com.devfalco.nummia.bill.dto;

import com.devfalco.nummia.bill.Bill;
import com.devfalco.nummia.transaction.TransactionType;
import com.devfalco.nummia.transaction.dto.TransactionResponse;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** status: PAID, OVERDUE (pendente e vencida) ou PENDING. */
public record BillResponse(
        UUID id,
        TransactionType type,
        String description,
        BigDecimal amount,
        LocalDate dueDate,
        TransactionResponse.Ref account,
        TransactionResponse.CategoryRef category,
        String notes,
        boolean monthly,
        String status,
        LocalDate paidAt,
        UUID transactionId,
        /** De quem é (null = da casa). */
        UUID personId
) {
    public static BillResponse from(Bill b, LocalDate today) {
        var a = b.getAccount();
        var c = b.getCategory();
        String status = b.getPaidAt() != null ? "PAID" : b.getDueDate().isBefore(today) ? "OVERDUE" : "PENDING";
        return new BillResponse(b.getId(), b.getType(), b.getDescription(), b.getAmount(), b.getDueDate(),
                a == null ? null : new TransactionResponse.Ref(a.getId(), a.getName()),
                c == null ? null : new TransactionResponse.CategoryRef(c.getId(), c.getName(), c.getColor(), c.getIcon()),
                b.getNotes(), b.isMonthly(), status, b.getPaidAt(), b.getTransactionId(),
                b.getPersonId());
    }
}
