package com.devfalco.nummia.goal;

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
@Table(name = "goals")
@Getter
@Setter
@NoArgsConstructor
public class Goal extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(length = 500)
    private String description;

    @Column(name = "target_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal targetAmount;

    @Column(name = "current_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal currentAmount = BigDecimal.ZERO;

    private LocalDate deadline;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private GoalStatus status = GoalStatus.ACTIVE;

    @Column(length = 40)
    private String icon;

    @Column(length = 7)
    private String color;

    /** Aporte automático: valor guardado todo mês (null = desligado). */
    @Column(name = "auto_amount", precision = 15, scale = 2)
    private BigDecimal autoAmount;

    /** Dia do mês do aporte automático (1 a 31). */
    @Column(name = "auto_day")
    private Integer autoDay;

    /** Próximo aporte automático. */
    @Column(name = "next_auto_date")
    private LocalDate nextAutoDate;

    /** O valor guardado acompanha o total da aba Investimentos (sem aportes à mão). */
    @Column(name = "linked_to_investments", nullable = false)
    private boolean linkedToInvestments;

    /** Renda passiva desejada por mês (só em metas ligadas aos investimentos). */
    @Column(name = "passive_income_target", precision = 15, scale = 2)
    private BigDecimal passiveIncomeTarget;
}
