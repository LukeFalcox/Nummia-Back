package com.devfalco.nummia.transaction;

import com.devfalco.nummia.account.AccountType;
import com.devfalco.nummia.account.FinancialAccount;
import com.devfalco.nummia.category.Category;
import com.devfalco.nummia.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Movimentação financeira: receita, despesa ou transferência entre contas. */
@Entity
@Table(name = "transactions")
@Getter
@Setter
@NoArgsConstructor
public class Transaction extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", nullable = false)
    private FinancialAccount account;

    /** Conta de destino (apenas para transferências). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "destination_account_id")
    private FinancialAccount destinationAccount;

    /** Categoria (obrigatória para receitas e despesas; nula em transferências). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private Category category;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransactionType type;

    /** Valor sempre positivo; o sentido é dado pelo tipo. */
    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 160)
    private String description;

    @Column(name = "transaction_date", nullable = false)
    private LocalDate date;

    @Column(length = 500)
    private String notes;

    @Column(nullable = false)
    private boolean recurring;

    /**
     * Só na movimentação mais recente de uma série recorrente: quando lançar a próxima. Ao lançar,
     * a nova movimentação passa a ser a "cabeça" da série e esta fica com null.
     */
    @Column(name = "next_occurrence")
    private java.time.LocalDate nextOccurrence;

    /** Dia do mês da série (1 a 31), para não "andar" nos meses mais curtos. */
    @Column(name = "recurrence_day")
    private Integer recurrenceDay;

    /** Compra parcelada: identifica as parcelas da mesma compra. */
    @Column(name = "installment_group")
    private UUID installmentGroup;

    /** Número desta parcela (1 a installmentTotal). */
    @Column(name = "installment_number")
    private Integer installmentNumber;

    @Column(name = "installment_total")
    private Integer installmentTotal;

    /** Quem lançou (na conta família, pode ser outra pessoa que não o dono dos dados). */
    @Column(name = "created_by")
    private UUID createdBy;

    /** De quem é, na conta família (null = da casa). */
    @Column(name = "person_id")
    private UUID personId;

    /**
     * Dinheiro que só mudou de lugar (aplicação, resgate, transferência para si): vale para o saldo
     * da conta, mas não é receita nem despesa. Null = ninguém disse ainda
     * (ver {@link #isOutsideTotals()}); false = conta normalmente.
     */
    @Column(name = "own_money")
    private Boolean ownMoney;

    /** Categoria padrão dos rendimentos e dividendos, em minúsculas. */
    static final String INVESTMENT_CATEGORY = "investimentos";

    /**
     * Fica no extrato e no saldo da conta, mas não entra nas receitas nem nas despesas. Vale o que a
     * pessoa disse; se ninguém disse, ficam fora a receita de investimentos (rendimentos, dividendos)
     * e tudo da conta da corretora, que é assunto da aba Investimentos.
     * A mesma regra para as consultas está em {@link TransactionRepository#OUTSIDE_TOTALS} e em
     * {@link TransactionSpecifications}.
     */
    public boolean isOutsideTotals() {
        if (type == TransactionType.TRANSFER) return false;
        if (ownMoney != null) return ownMoney;
        return account.getType() == AccountType.INVESTMENT || type == TransactionType.INCOME
                && category != null && INVESTMENT_CATEGORY.equalsIgnoreCase(category.getName());
    }
}
