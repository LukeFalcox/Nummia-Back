package com.devfalco.nummia.transaction.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/** @param ownMoney true = só mudou de lugar; false = é receita ou despesa de verdade */
public record OwnMoneyRequest(@NotEmpty @Size(max = 5000) List<@NotNull UUID> ids, @NotNull Boolean ownMoney) {
}
