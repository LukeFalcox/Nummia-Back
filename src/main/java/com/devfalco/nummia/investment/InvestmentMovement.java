package com.devfalco.nummia.investment;

import com.devfalco.nummia.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Uma linha da planilha de Movimentação da B3: compra, venda, provento ou evento do ativo. */
@Entity
@Table(name = "investment_movements")
@Getter
@Setter
@NoArgsConstructor
public class InvestmentMovement extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private LocalDate date;

    /** Entrada (Credito) ou saída (Debito). */
    @Column(nullable = false)
    private boolean credit;

    /** Coluna "Movimentação" da B3, sem acentos e em minúsculas (ex.: "rendimento"). */
    @Column(nullable = false, length = 80)
    private String kind;

    @Column(nullable = false, length = 200)
    private String product;

    /** Código de negociação (null para renda fixa e Tesouro). */
    @Column(length = 12)
    private String ticker;

    @Column(precision = 20, scale = 8)
    private BigDecimal quantity;

    @Column(name = "unit_price", precision = 20, scale = 8)
    private BigDecimal unitPrice;

    @Column(precision = 15, scale = 2)
    private BigDecimal amount;
}
