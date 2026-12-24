package com.devfalco.nummia.whatsapp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/** Mensagem já tratada (sem o texto): evita lançar de novo e permite desfazer. */
@Entity
@Table(name = "whatsapp_messages")
@Getter
@Setter
@NoArgsConstructor
public class WhatsappMessage {

    @Id
    @Column(length = 200)
    private String id;

    @Column(name = "user_id")
    private UUID userId;

    /** Ids dos lançamentos criados, separados por vírgula. */
    @Column(name = "transaction_ids", length = 400)
    private String transactionIds;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;
}
