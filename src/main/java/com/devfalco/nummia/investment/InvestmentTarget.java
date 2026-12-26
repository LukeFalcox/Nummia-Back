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
import java.util.UUID;

/** Quanto da carteira a pessoa quer em uma classe, em %. */
@Entity
@Table(name = "investment_targets")
@Getter
@Setter
@NoArgsConstructor
public class InvestmentTarget extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "asset_class", nullable = false, length = 20)
    private AssetClass assetClass;

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal percent;
}
