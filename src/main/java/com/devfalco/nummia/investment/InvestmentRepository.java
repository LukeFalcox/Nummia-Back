package com.devfalco.nummia.investment;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InvestmentRepository extends JpaRepository<Investment, UUID> {

    List<Investment> findByUserIdOrderByBalanceDesc(UUID userId);

    List<Investment> findByConnectionId(UUID connectionId);

    Optional<Investment> findByIdAndUserId(UUID id, UUID userId);
}
