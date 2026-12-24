package com.devfalco.nummia.whatsapp;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

/** Respostas enviadas no mês para cada remetente. */
@Entity
@Table(name = "whatsapp_usage")
@Getter
@Setter
@NoArgsConstructor
public class WhatsappUsage {

    @Embeddable
    public record Key(@Column(name = "usage_month", length = 7) String month,
                      @Column(name = "sender", length = 64) String sender) implements Serializable {
    }

    @EmbeddedId
    private Key key;

    @Column(nullable = false)
    private int replies;

    public WhatsappUsage(Key key) {
        this.key = key;
    }
}
