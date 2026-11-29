package com.devfalco.nummia.auth;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, UUID> {

    Optional<PasswordResetToken> findByTokenHash(String tokenHash);

    boolean existsByUserIdAndCreatedAtAfter(UUID userId, Instant after);

    /** Invalida os links ainda não usados do usuário (só o mais recente vale). */
    @Modifying
    @Query("update PasswordResetToken t set t.usedAt = :now where t.userId = :userId and t.usedAt is null")
    int invalidateAllByUserId(UUID userId, Instant now);

    @Modifying
    @Query("delete from PasswordResetToken t where t.expiresAt < :before or t.usedAt is not null")
    int deleteExpiredOrUsed(Instant before);
}
