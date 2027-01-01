package com.devfalco.nummia.transaction.dto;

import com.devfalco.nummia.household.PersonFilter;
import com.devfalco.nummia.transaction.TransactionType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * @param daily só o dia a dia do banco: sem o que fica fora das receitas e despesas (aplicações, resgates,
 *              rendimentos, transferências para si) e sem nada da conta da corretora
 */
public record TransactionFilter(
        LocalDate from,
        LocalDate to,
        TransactionType type,
        UUID accountId,
        UUID categoryId,
        BigDecimal minAmount,
        BigDecimal maxAmount,
        Boolean recurring,
        String search,
        PersonFilter person,
        boolean daily
) {
}
