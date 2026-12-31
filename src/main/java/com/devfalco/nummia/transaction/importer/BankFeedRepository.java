package com.devfalco.nummia.transaction.importer;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BankFeedRepository extends JpaRepository<BankFeed, UUID> {

    List<BankFeed> findByUserIdOrderByCreatedAtAsc(UUID userId);

    List<BankFeed> findByConnectionId(UUID connectionId);

    Optional<BankFeed> findByIdAndUserId(UUID id, UUID userId);
}
