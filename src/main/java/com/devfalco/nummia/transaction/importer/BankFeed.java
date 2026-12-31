package com.devfalco.nummia.transaction.importer;

import com.devfalco.nummia.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Conta ou cartão que uma conexão do Open Finance oferece para o extrato automático. */
@Entity
@Table(name = "bank_feeds")
@Getter
@Setter
@NoArgsConstructor
public class BankFeed extends BaseEntity {

    public enum Kind { BANK, CREDIT }

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "connection_id", nullable = false)
    private UUID connectionId;

    /** Id da conta na Pluggy; muda quando a autorização é refeita. */
    @Column(name = "external_id", nullable = false, length = 64)
    private String externalId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Kind kind;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(length = 40)
    private String number;

    /** Saldo informado pelo banco (no cartão, o limite usado). */
    @Column(precision = 15, scale = 2)
    private BigDecimal balance;

    /** Conta do Nummia que recebe os lançamentos; nulo = extrato automático desligado. */
    @Column(name = "account_id")
    private UUID accountId;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "last_synced_at")
    private Instant lastSyncedAt;

    public boolean isActive() {
        return accountId != null;
    }
}
