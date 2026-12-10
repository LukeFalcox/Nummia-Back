package com.devfalco.nummia.household.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * role: NONE (sem conta família), OWNER (dono dos dados) ou MEMBER (usa os dados do dono).
 * {@code people} inclui o dono e os membros.
 */
public record HouseholdResponse(
        String role,
        Person owner,
        List<Person> people,
        List<Invite> invites,
        int maxMembers,
        boolean premium
) {
    public record Person(UUID id, String name, String email, boolean owner, Instant since) {
    }

    public record Invite(UUID id, String email, Instant expiresAt) {
    }
}
