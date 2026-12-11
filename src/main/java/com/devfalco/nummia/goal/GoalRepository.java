package com.devfalco.nummia.goal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GoalRepository extends JpaRepository<Goal, UUID> {

    List<Goal> findByUserIdOrderByCreatedAtDesc(UUID userId);

    List<Goal> findByUserIdAndStatusOrderByDeadlineAsc(UUID userId, GoalStatus status);

    Optional<Goal> findByIdAndUserId(UUID id, UUID userId);

    long countByUserIdAndStatus(UUID userId, GoalStatus status);

    @org.springframework.data.jpa.repository.Query("select g.id from Goal g where g.nextAutoDate <= :date")
    List<UUID> findDueAutoContributionIds(java.time.LocalDate date);
}
