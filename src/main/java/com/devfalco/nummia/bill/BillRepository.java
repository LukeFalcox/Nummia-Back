package com.devfalco.nummia.bill;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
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

    /** Entre as movimentações informadas, as que já são o pagamento de uma conta. */
    @Query("select b.transactionId from Bill b where b.userId = :userId and b.transactionId in :ids")
    Set<UUID> findUsedTransactionIds(UUID userId, Collection<UUID> ids);

    /** Movimentações criadas ao marcar uma conta como paga no período (não as que já existiam). */
    @Query("""
            select b.transactionId from Bill b
            where b.userId = :userId and b.transactionId is not null and b.transactionLinked = false
              and b.paidAt between :from and :to""")
    Set<UUID> findCreatedTransactionIds(UUID userId, LocalDate from, LocalDate to);

    boolean existsByUserIdAndDescriptionAndDueDate(UUID userId, String description, LocalDate dueDate);
}
