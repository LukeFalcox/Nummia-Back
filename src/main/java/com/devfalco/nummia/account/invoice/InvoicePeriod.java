package com.devfalco.nummia.account.invoice;

import java.time.LocalDate;
import java.time.YearMonth;

/**
 * Período de uma fatura de cartão. A fatura é identificada pelo mês do vencimento. Compras feitas
 * a partir do dia do fechamento entram na fatura seguinte. Sem dia de fechamento, a fatura é o mês
 * do calendário.
 */
public record InvoicePeriod(YearMonth month, LocalDate start, LocalDate end, LocalDate closingDate, LocalDate dueDate) {

    public static InvoicePeriod of(YearMonth month, Integer closingDay, Integer dueDay) {
        if (closingDay == null) {
            return new InvoicePeriod(month, month.atDay(1), month.atEndOfMonth(), null,
                    dueDay == null ? null : day(month, dueDay));
        }
        LocalDate closing = closing(month, closingDay, dueDay);
        LocalDate previousClosing = closing(month.minusMonths(1), closingDay, dueDay);
        return new InvoicePeriod(month, previousClosing, closing.minusDays(1), closing,
                dueDay == null ? null : day(month, dueDay));
    }

    /** Fatura em que cai uma compra feita na data. */
    public static InvoicePeriod containing(LocalDate date, Integer closingDay, Integer dueDay) {
        YearMonth month = YearMonth.from(date);
        InvoicePeriod p = of(month, closingDay, dueDay);
        while (date.isAfter(p.end())) {
            month = month.plusMonths(1);
            p = of(month, closingDay, dueDay);
        }
        while (date.isBefore(p.start())) {
            month = month.minusMonths(1);
            p = of(month, closingDay, dueDay);
        }
        return p;
    }

    /** O fechamento cai no mês do vencimento se vier antes dele; senão, no mês anterior. */
    private static LocalDate closing(YearMonth dueMonth, int closingDay, Integer dueDay) {
        boolean sameMonth = dueDay == null || dueDay > closingDay;
        return day(sameMonth ? dueMonth : dueMonth.minusMonths(1), closingDay);
    }

    private static LocalDate day(YearMonth month, int day) {
        return month.atDay(Math.min(day, month.lengthOfMonth()));
    }
}
