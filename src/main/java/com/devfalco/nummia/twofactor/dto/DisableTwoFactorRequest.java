package com.devfalco.nummia.twofactor.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DisableTwoFactorRequest(@NotBlank String password, @NotBlank @Size(max = 20) String code) {
}
