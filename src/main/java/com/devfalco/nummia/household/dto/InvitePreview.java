package com.devfalco.nummia.household.dto;

import java.time.Instant;

/** O que a pessoa convidada vê antes de aceitar. */
public record InvitePreview(String ownerName, String email, Instant expiresAt, boolean emailMatches,
                            boolean hasOwnData) {
}
