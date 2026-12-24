package com.devfalco.nummia.whatsapp;

import com.devfalco.nummia.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/** WhatsApp de um usuário: o número conectado e, enquanto conecta, o código que ele deve enviar. */
@Entity
@Table(name = "whatsapp_links")
@Getter
@Setter
@NoArgsConstructor
public class WhatsappLink extends BaseEntity {

    @Column(name = "user_id", nullable = false, unique = true)
    private UUID userId;

    /** Telefone com DDI (wa_id). A Meta pode omitir para quem usa nome de usuário. */
    @Column(length = 20)
    private String phone;

    /** Id da pessoa para o nosso número (business-scoped user id). Muda se ela trocar de telefone. */
    @Column(name = "meta_user_id", length = 150)
    private String metaUserId;

    @Column(name = "code_hash", length = 64)
    private String codeHash;

    @Column(name = "code_expires_at")
    private Instant codeExpiresAt;

    /** Conta usada quando a mensagem não diz qual é (null = escolha automática). */
    @Column(name = "default_account_id")
    private UUID defaultAccountId;

    public boolean isConnected() {
        return phone != null || metaUserId != null;
    }
}
