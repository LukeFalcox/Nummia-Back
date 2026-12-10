package com.devfalco.nummia.bill.dto;

import java.math.BigDecimal;

/** Totais pendentes do período (e vencidos de antes), e o que já foi pago/recebido. */
public record BillSummary(
        BigDecimal toPay,
        BigDecimal toReceive,
        BigDecimal paid,
        BigDecimal received,
        BigDecimal overdue,
        long overdueCount
) {
}
