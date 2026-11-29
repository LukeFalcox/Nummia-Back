package com.devfalco.nummia.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Segunda etapa do login: desafio recebido + código do app (ou código de recuperação). */
public record TwoFactorLoginRequest(@NotBlank @Size(max = 200) String challengeToken,
                                    @NotBlank @Size(max = 20) String code) {
}
