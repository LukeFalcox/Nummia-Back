package com.devfalco.nummia.transaction;

import java.time.LocalDate;
import java.time.YearMonth;

/** Datas das movimentações recorrentes (mensais). */
public final class Recurrence {

    private Recurrence() {
    }

    /**
     * Próxima ocorrência depois de {@code date}, no dia {@code day} do mês seguinte (ou no último
     * dia, em meses mais curtos). Usar o dia original evita que 31/01 vire 28/02 e depois 28/03.
     */
    public static LocalDate next(LocalDate date, int day) {
        YearMonth month = YearMonth.from(date).plusMonths(1);
        return month.atDay(Math.min(day, month.lengthOfMonth()));
    }
}
