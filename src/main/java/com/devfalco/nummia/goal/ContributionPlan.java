package com.devfalco.nummia.goal;

import com.devfalco.nummia.common.BaseEntity;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Um mês do diário de aportes. Não mexe em metas, contas nem na carteira: é só o plano da pessoa. */
@Entity
@Table(name = "contribution_plans")
@Getter
@Setter
@NoArgsConstructor
public class ContributionPlan extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    /** Primeiro dia do mês. */
    @Column(name = "plan_month", nullable = false)
    private LocalDate month;

    @Column(name = "total_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal totalAmount = BigDecimal.ZERO;

    @Column(length = 500)
    private String note;

    @ElementCollection
    @CollectionTable(name = "contribution_plan_items", joinColumns = @JoinColumn(name = "plan_id"))
    @OrderColumn(name = "item_position")
    private List<Item> items = new ArrayList<>();

    @Embeddable
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Item {

        @Column(nullable = false, length = 80)
        private String name;

        @Column(nullable = false, precision = 15, scale = 2)
        private BigDecimal amount;

        /** Rendimento esperado em % ao ano, escolhido pela pessoa (null = não informado). */
        @Column(name = "annual_rate", precision = 5, scale = 2)
        private BigDecimal annualRate;

        /** Quanto foi investido de verdade (null = ainda não investiu). */
        @Column(name = "invested_amount", precision = 15, scale = 2)
        private BigDecimal investedAmount;
    }
}
