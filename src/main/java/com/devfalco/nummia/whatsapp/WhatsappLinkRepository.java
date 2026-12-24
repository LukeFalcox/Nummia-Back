package com.devfalco.nummia.whatsapp;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface WhatsappLinkRepository extends JpaRepository<WhatsappLink, UUID> {

    Optional<WhatsappLink> findByUserId(UUID userId);

    Optional<WhatsappLink> findByPhone(String phone);

    Optional<WhatsappLink> findByMetaUserId(String metaUserId);

    Optional<WhatsappLink> findByCodeHash(String codeHash);
}
