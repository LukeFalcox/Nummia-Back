package com.devfalco.nummia.whatsapp.dto;

import java.util.UUID;

/** @param accountId conta padrão, ou null para o Nummia escolher */
public record DefaultAccountRequest(UUID accountId) {
}
