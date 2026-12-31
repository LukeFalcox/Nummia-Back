package com.devfalco.nummia.investment.fundamentals;

import com.devfalco.nummia.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

/** Dados públicos de um código de negociação, já calculados. Não tem nada de usuário. */
@Entity
@Table(name = "asset_fundamentals")
@Getter
@Setter
@NoArgsConstructor
public class AssetFundamentals extends BaseEntity {

    public enum Kind { FUND, COMPANY }

    @Column(nullable = false, length = 12)
    private String ticker;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Kind kind;

    /** Data do informe usado. */
    @Column(name = "reference_date", nullable = false)
    private LocalDate referenceDate;

    /** {@link FundData} ou {@link CompanyData} em JSON. */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String data;

    @Column(name = "checked_at", nullable = false)
    private Instant checkedAt;
}
