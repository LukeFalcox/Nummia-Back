package com.devfalco.nummia.push;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PushSubscriptionRepository extends JpaRepository<PushSubscription, UUID> {

    Optional<PushSubscription> findByEndpoint(String endpoint);

    List<PushSubscription> findByUserIdOrderByUpdatedAtDesc(UUID userId);

    /** Aparelhos das pessoas informadas que não desligaram as notificações no perfil. */
    @Query("""
            select s from PushSubscription s
            where s.userId in :userIds
              and exists (select 1 from User u where u.id = s.userId and u.notificationsEnabled = true)""")
    List<PushSubscription> findActive(Collection<UUID> userIds);

    @Transactional
    @Modifying
    @Query("delete from PushSubscription s where s.endpoint = :endpoint")
    void deleteByEndpoint(String endpoint);

    @Transactional
    @Modifying
    @Query("delete from PushSubscription s where s.endpoint = :endpoint and s.userId = :userId")
    void deleteByEndpointAndUserId(String endpoint, UUID userId);
}
