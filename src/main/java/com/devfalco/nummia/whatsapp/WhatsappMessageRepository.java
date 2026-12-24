package com.devfalco.nummia.whatsapp;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface WhatsappMessageRepository extends JpaRepository<WhatsappMessage, String> {

    Optional<WhatsappMessage> findFirstByUserIdAndTransactionIdsIsNotNullAndReceivedAtAfterOrderByReceivedAtDesc(
            UUID userId, Instant after);

    @Modifying
    @Query("delete from WhatsappMessage m where m.receivedAt < :before")
    int deleteOlderThan(Instant before);
}
