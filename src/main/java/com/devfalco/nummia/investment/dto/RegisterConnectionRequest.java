package com.devfalco.nummia.investment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** @param itemId id do item que o widget Pluggy Connect devolveu no onSuccess */
public record RegisterConnectionRequest(@NotBlank @Size(max = 64) String itemId) {
}
