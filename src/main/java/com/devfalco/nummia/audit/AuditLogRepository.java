package com.devfalco.nummia.audit;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {
    List<AuditLog> findByUserIdOrderByCreatedAtDesc(UUID userId);

    long countByUserIdAndActionAndCreatedAtAfter(UUID userId, String action, Instant after);
}
