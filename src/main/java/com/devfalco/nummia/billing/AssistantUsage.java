package com.devfalco.nummia.billing;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.util.UUID;

/** Perguntas feitas ao assistente em um mês (YYYY-MM). */
@Entity
@Table(name = "assistant_usage")
@Getter
@Setter
@NoArgsConstructor
public class AssistantUsage {

    @Embeddable
    public record Key(@Column(name = "user_id") UUID userId, @Column(name = "usage_month") String month)
            implements Serializable {
    }

    @EmbeddedId
    private Key id;

    @Column(nullable = false)
    private int questions;

    public AssistantUsage(Key id) {
        this.id = id;
    }
}
