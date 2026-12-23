package com.devfalco.nummia.auth;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /** Encerra todas as sessões, inclusive a tolerância dos tokens recém-trocados. */
    @Modifying
    @Query("update RefreshToken r set r.revoked = true, r.rotatedAt = null where r.userId = :userId")
    int revokeAllByUserId(UUID userId);

    @Modifying
    @Query("""
            delete from RefreshToken r where r.expiresAt < :now
              or (r.revoked = true and (r.rotatedAt is null or r.rotatedAt < :rotatedBefore))""")
    int deleteExpiredOrRevoked(Instant now, Instant rotatedBefore);
}
