package com.devfalco.nummia.account.invoice;

import com.devfalco.nummia.transaction.dto.TransactionResponse;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

/**
 * Fatura de um cartão. {@code total} = despesas menos estornos do período (pagamentos de fatura,
 * que são transferências para o cartão, não entram). {@code transactions} só vem no detalhe.
 */
public record InvoiceResponse(
        YearMonth month,
        LocalDate periodStart,
        LocalDate periodEnd,
        LocalDate closingDate,
        LocalDate dueDate,
        InvoiceStatus status,
        BigDecimal total,
        List<TransactionResponse> transactions
) {
}
