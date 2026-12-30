package com.devfalco.nummia.investment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * @param itemId       id do item que o widget Pluggy Connect devolveu, ou o código copiado do MeuPluggy
 * @param connectionId conexão do MeuPluggy que passa a usar este código (null = conexão nova)
 */
public record RegisterConnectionRequest(@NotBlank @Size(max = 64) String itemId, UUID connectionId) {
}
