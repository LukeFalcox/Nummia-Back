package com.devfalco.nummia.whatsapp;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface WhatsappUsageRepository extends JpaRepository<WhatsappUsage, WhatsappUsage.Key> {

    @Query("select coalesce(sum(u.replies), 0) from WhatsappUsage u where u.key.month = :month")
    long totalReplies(String month);

    @Modifying
    @Query("delete from WhatsappUsage u where u.key.month < :month")
    int deleteBefore(String month);
}
