package com.devfalco.nummia.common;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class Periods {

    private static final DateTimeFormatter LONG_MONTH =
            DateTimeFormatter.ofPattern("MMMM 'de' yyyy", Locale.of("pt", "BR"));

    private Periods() {
    }

    public static YearMonth orCurrent(YearMonth month) {
        return month != null ? month : YearMonth.now();
    }

    /** Mês para textos: {@code dezembro de 2026}. */
    public static String format(YearMonth month) {
        return month.format(LONG_MONTH);
    }

    public static LocalDate start(YearMonth month) {
        return month.atDay(1);
    }

    public static LocalDate end(YearMonth month) {
        return month.atEndOfMonth();
    }
}
