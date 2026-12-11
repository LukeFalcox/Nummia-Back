package com.devfalco.nummia.household;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface HouseholdInviteRepository extends JpaRepository<HouseholdInvite, UUID> {

    Optional<HouseholdInvite> findByTokenHash(String tokenHash);

    List<HouseholdInvite> findByOwnerIdAndAcceptedAtIsNullAndExpiresAtAfterOrderByCreatedAt(UUID ownerId, Instant now);

    Optional<HouseholdInvite> findByIdAndOwnerId(UUID id, UUID ownerId);
}
