package com.devfalco.nummia.notification;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;
import java.util.UUID;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    /** {@code withNews} falso esconde as notícias de quem não ativou (o sino é um só na conta família). */
    @Query("""
            select n from Notification n
            where n.userId = :userId and (:unreadOnly = false or n.read = false)
              and (:withNews = true or n.type <> com.devfalco.nummia.notification.NotificationType.INVESTMENT_NEWS)
            order by n.createdAt desc
            """)
    Page<Notification> findVisible(UUID userId, boolean unreadOnly, boolean withNews, Pageable pageable);

    @Query("""
            select count(n) from Notification n
            where n.userId = :userId and n.read = false
              and (:withNews = true or n.type <> com.devfalco.nummia.notification.NotificationType.INVESTMENT_NEWS)
            """)
    long countUnread(UUID userId, boolean withNews);

    Optional<Notification> findByIdAndUserId(UUID id, UUID userId);

    boolean existsByUserIdAndReferenceKey(UUID userId, String referenceKey);

    @Modifying
    @Query("update Notification n set n.read = true where n.userId = :userId and n.read = false")
    int markAllRead(UUID userId);
}
