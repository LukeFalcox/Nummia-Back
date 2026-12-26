package com.devfalco.nummia.investment;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface InvestmentTargetRepository extends JpaRepository<InvestmentTarget, UUID> {

    List<InvestmentTarget> findByUserId(UUID userId);

    void deleteByUserId(UUID userId);
}
