package com.devfalco.nummia.twofactor.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Código de 6 dígitos do app autenticador (ou código de recuperação, quando aceito). */
public record TwoFactorCodeRequest(@NotBlank @Size(max = 20) String code) {
}
