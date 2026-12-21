package com.devfalco.nummia.investment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OpenFinanceConnectionRepository extends JpaRepository<OpenFinanceConnection, UUID> {

    List<OpenFinanceConnection> findByUserIdOrderByCreatedAtAsc(UUID userId);

    Optional<OpenFinanceConnection> findByIdAndUserId(UUID id, UUID userId);

    Optional<OpenFinanceConnection> findByItemId(String itemId);

    long countByUserId(UUID userId);

    @Query("select c.id from OpenFinanceConnection c")
    List<UUID> findAllIds();
}
