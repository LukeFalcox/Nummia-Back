package com.devfalco.nummia.user;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    @Query("select u.id from User u where u.notificationsEnabled = true")
    List<UUID> findIdsWithNotificationsEnabled();

    @Query("select u.id from User u where u.newsAlertsEnabled = true")
    List<UUID> findIdsWithNewsAlerts();

    /**
     * Quem se cadastrou no período, aceita notificações, nunca lançou nada (nem na conta de
     * outra pessoa, pela conta família) e ainda não tem {@code sentAction} na auditoria.
     * Endereços {@code .test} são contas de teste e não existem.
     */
    @Query("""
            select u from User u
            where u.createdAt > :from and u.createdAt <= :to
              and u.notificationsEnabled = true
              and lower(u.email) not like '%.test'
              and not exists (select 1 from Transaction t where t.userId = u.id or t.createdBy = u.id)
              and not exists (select 1 from AuditLog a where a.userId = u.id and a.action = :sentAction)
            order by u.createdAt
            """)
    List<User> findWithoutTransactions(Instant from, Instant to, String sentAction);

    /**
     * Quem aceita notificações e ainda não tem {@code sentAction} na auditoria para o mês
     * ({@code details}). Endereços {@code .test} são contas de teste e não existem.
     */
    @Query("""
            select u from User u
            where u.notificationsEnabled = true
              and lower(u.email) not like '%.test'
              and not exists (select 1 from AuditLog a
                              where a.userId = u.id and a.action = :sentAction and a.details = :month)
            order by u.createdAt
            """)
    List<User> findWithoutMonthlyReport(String sentAction, String month);

    /**
     * Quem já importou da B3, mas não depois de {@code recent}, aceita notificações e ainda não tem
     * {@code sentAction} na auditoria para o mês ({@code details}).
     */
    @Query("""
            select u from User u
            where u.notificationsEnabled = true
              and lower(u.email) not like '%.test'
              and (exists (select 1 from Investment i where i.userId = u.id
                             and i.source = com.devfalco.nummia.investment.InvestmentSource.B3)
                   or exists (select 1 from InvestmentMovement m where m.userId = u.id))
              and not exists (select 1 from Investment i where i.userId = u.id
                                and i.source = com.devfalco.nummia.investment.InvestmentSource.B3
                                and i.createdAt > :recent)
              and not exists (select 1 from InvestmentMovement m where m.userId = u.id and m.createdAt > :recent)
              and not exists (select 1 from AuditLog a
                              where a.userId = u.id and a.action = :sentAction and a.details = :month)
            order by u.createdAt
            """)
    List<User> findDueForB3Import(String sentAction, String month, Instant recent);
}
