package com.devfalco.nummia.push;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** Par de chaves VAPID, cifrado. Só existe uma linha. */
@Entity
@Table(name = "push_keys")
@Getter
@NoArgsConstructor
@AllArgsConstructor
class PushKey {

    static final int ID = 1;

    @Id
    private Integer id;

    @Column(name = "encrypted_jwk", nullable = false, length = 1000)
    private String encryptedJwk;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
