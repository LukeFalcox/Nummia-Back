package com.devfalco.nummia.whatsapp.dto;

import java.time.Instant;

/** @param link abre o WhatsApp com a mensagem de conexão pronta */
public record LinkCodeResponse(String message, String link, Instant expiresAt) {
}
