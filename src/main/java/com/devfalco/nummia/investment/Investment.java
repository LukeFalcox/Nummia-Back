package com.devfalco.nummia.investment;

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
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "investments")
@Getter
@Setter
@NoArgsConstructor
public class Investment extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    /** Conexão do Open Finance de onde veio (null = manual). */
    @Column(name = "connection_id")
    private UUID connectionId;

    /** Id do investimento na Pluggy. */
    @Column(name = "external_id", length = 64)
    private String externalId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private InvestmentSource source;

    @Column(nullable = false, length = 200)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private InvestmentType type;

    @Column(length = 40)
    private String subtype;

    @Column(length = 120)
    private String institution;

    /** Ticker ou código do título. */
    @Column(length = 40)
    private String code;

    /** Saldo bruto atual. */
    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal balance;

    /** Quanto foi aplicado (para calcular o rendimento). */
    @Column(name = "invested_amount", precision = 15, scale = 2)
    private BigDecimal investedAmount;

    @Column(precision = 20, scale = 8)
    private BigDecimal quantity;

    /** Taxa anual contratada (ex.: 110 para 110% do CDI, 12.5 para 12,5% a.a.). */
    @Column(name = "annual_rate", precision = 10, scale = 4)
    private BigDecimal annualRate;

    /** Indexador: CDI, SELIC, IPCA... */
    @Column(name = "rate_type", length = 20)
    private String rateType;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(length = 300)
    private String note;
}
