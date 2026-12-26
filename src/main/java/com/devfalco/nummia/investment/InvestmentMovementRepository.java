package com.devfalco.nummia.investment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface InvestmentMovementRepository extends JpaRepository<InvestmentMovement, UUID> {

    List<InvestmentMovement> findByUserIdOrderByDateAsc(UUID userId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from InvestmentMovement m where m.userId = :userId and m.date between :from and :to")
    void deletePeriod(UUID userId, LocalDate from, LocalDate to);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from InvestmentMovement m where m.userId = :userId")
    void deleteAllOf(UUID userId);
}
