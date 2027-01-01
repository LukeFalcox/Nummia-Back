package com.devfalco.nummia.goal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ContributionPlanRepository extends JpaRepository<ContributionPlan, UUID> {

    List<ContributionPlan> findByUserIdOrderByMonth(UUID userId);

    Optional<ContributionPlan> findByUserIdAndMonth(UUID userId, LocalDate month);
}
