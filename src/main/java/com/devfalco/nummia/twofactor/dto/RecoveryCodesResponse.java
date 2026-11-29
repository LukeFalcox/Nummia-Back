package com.devfalco.nummia.twofactor.dto;

import java.util.List;

/** Códigos de recuperação em texto puro: só são mostrados uma vez. */
public record RecoveryCodesResponse(List<String> recoveryCodes) {
}
