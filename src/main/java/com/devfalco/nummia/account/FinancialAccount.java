package com.devfalco.nummia.account;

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
import java.util.UUID;

/** Conta financeira do usuário (conta corrente, poupança, carteira, cartão...). */
@Entity
@Table(name = "accounts")
@Getter
@Setter
@NoArgsConstructor
public class FinancialAccount extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(nullable = false, length = 80)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AccountType type;

    @Column(length = 80)
    private String institution;

    @Column(name = "initial_balance", nullable = false, precision = 15, scale = 2)
    private BigDecimal initialBalance = BigDecimal.ZERO;

    @Column(name = "credit_limit", precision = 15, scale = 2)
    private BigDecimal creditLimit;

    /** Cartão de crédito: dia do fechamento da fatura (compras a partir dele vão para a próxima). */
    @Column(name = "closing_day")
    private Integer closingDay;

    /** Cartão de crédito: dia do vencimento da fatura. */
    @Column(name = "due_day")
    private Integer dueDay;

    @Column(length = 7)
    private String color;

    @Column(nullable = false)
    private boolean archived;

    /** De quem é, na conta família (null = da casa). */
    @Column(name = "person_id")
    private UUID personId;
}
