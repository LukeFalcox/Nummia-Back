package com.devfalco.nummia.bill;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BillRepository extends JpaRepository<Bill, UUID> {

    @EntityGraph(attributePaths = {"account", "category"})
    Optional<Bill> findByIdAndUserId(UUID id, UUID userId);

    /** Contas do período e as pendentes vencidas antes dele. */
    @EntityGraph(attributePaths = {"account", "category"})
    @Query("""
            select b from Bill b
            where b.userId = :userId
              and ((b.dueDate between :from and :to) or (b.paidAt is null and b.dueDate < :from and :includeOverdue = true))
            order by b.dueDate, b.createdAt""")
    List<Bill> findForPeriod(UUID userId, LocalDate from, LocalDate to, boolean includeOverdue);

    /** Pendentes que vencem até a data (para os lembretes). */
    @Query("select b from Bill b where b.userId = :userId and b.paidAt is null and b.dueDate <= :until order by b.dueDate")
    List<Bill> findPendingUntil(UUID userId, LocalDate until);

    boolean existsByUserIdAndDescriptionAndDueDate(UUID userId, String description, LocalDate dueDate);
}
