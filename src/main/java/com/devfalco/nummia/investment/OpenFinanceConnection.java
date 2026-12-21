package com.devfalco.nummia.investment;

import com.devfalco.nummia.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/** Consentimento do usuário numa instituição pelo Open Finance (um "item" da Pluggy). */
@Entity
@Table(name = "open_finance_connections")
@Getter
@Setter
@NoArgsConstructor
public class OpenFinanceConnection extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "item_id", nullable = false, length = 64)
    private String itemId;

    @Column(nullable = false, length = 120)
    private String institution;

    @Column(name = "image_url", length = 500)
    private String imageUrl;

    @Column(name = "primary_color", length = 7)
    private String primaryColor;

    /** Status do item na Pluggy: UPDATED, UPDATING, LOGIN_ERROR, OUTDATED, WAITING_USER_INPUT. */
    @Column(nullable = false, length = 40)
    private String status;

    @Column(name = "error_message", length = 500)
    private String errorMessage;

    @Column(name = "last_synced_at")
    private Instant lastSyncedAt;
}
