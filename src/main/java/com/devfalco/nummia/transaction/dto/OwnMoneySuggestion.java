package com.devfalco.nummia.transaction.dto;

import com.devfalco.nummia.transaction.TransactionType;
import com.devfalco.nummia.transaction.importer.OwnMoneyDetector;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Lançamento que hoje conta como receita ou despesa, mas parece dinheiro da própria pessoa. */
public record OwnMoneySuggestion(UUID id, LocalDate date, String description, BigDecimal amount,
                                 TransactionType type, String accountName, OwnMoneyDetector.Reason reason) {
}
