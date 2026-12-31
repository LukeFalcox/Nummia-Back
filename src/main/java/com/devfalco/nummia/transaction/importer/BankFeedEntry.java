package com.devfalco.nummia.transaction.importer;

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

/** Lançamento do banco já lido, e a movimentação do Nummia que corresponde a ele. */
@Entity
@Table(name = "bank_feed_entries")
@Getter
@Setter
@NoArgsConstructor
public class BankFeedEntry extends BaseEntity {

    /**
     * CREATED = a movimentação foi criada pelo extrato automático; MATCHED = já existia no Nummia;
     * CONVERTED = já existia como despesa (pagamento de fatura) e virou transferência para o cartão.
     */
    public enum Origin { CREATED, MATCHED, CONVERTED }

    @Column(name = "feed_id", nullable = false)
    private UUID feedId;

    @Column(name = "external_id", nullable = false, length = 64)
    private String externalId;

    /** Nulo = a pessoa apagou a movimentação no Nummia. */
    @Column(name = "transaction_id")
    private UUID transactionId;

    @Column(name = "entry_date", nullable = false)
    private LocalDate date;

    /** Positivo = entrou; negativo = saiu. */
    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    /** Compra de fatura aberta: ainda pode mudar de valor ou sumir. */
    @Column(nullable = false)
    private boolean pending;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Origin origin;

    /** Em CONVERTED, a categoria da despesa, para poder desfazer. */
    @Column(name = "previous_category_id")
    private UUID previousCategoryId;
}
