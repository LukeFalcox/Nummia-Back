package com.devfalco.nummia.survey;

import com.devfalco.nummia.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/** Resposta da pesquisa de uso. Com {@code dismissed} = true a pessoa preferiu não responder. */
@Entity
@Table(name = "usage_surveys")
@Getter
@Setter
@NoArgsConstructor
public class UsageSurvey extends BaseEntity {

    @Column(name = "user_id", nullable = false, unique = true)
    private UUID userId;

    /** Códigos de {@link UsageReason} separados por vírgula. */
    @Column(length = 200)
    private String reasons;

    @Column(name = "other_reason", length = 200)
    private String otherReason;

    /** "O que falta no Nummia para você?" (opcional). */
    @Column(length = 500)
    private String missing;

    @Column(nullable = false)
    private boolean dismissed;
}
