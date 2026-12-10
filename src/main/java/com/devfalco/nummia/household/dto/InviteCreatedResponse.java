package com.devfalco.nummia.household.dto;

import java.time.Instant;
import java.util.UUID;

/** O link só é mostrado agora (o token não fica guardado): dá para mandar pelo WhatsApp também. */
public record InviteCreatedResponse(UUID id, String email, Instant expiresAt, String link) {
}
