package com.devfalco.nummia.bill;

import com.devfalco.nummia.account.FinancialAccount;
import com.devfalco.nummia.category.Category;
import com.devfalco.nummia.common.BaseEntity;
import com.devfalco.nummia.transaction.TransactionType;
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

/** Conta a pagar (EXPENSE) ou a receber (INCOME) com vencimento. Paga quando {@code paidAt} != null. */
@Entity
@Table(name = "bills")
@Getter
@Setter
@NoArgsConstructor
public class Bill extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransactionType type;

    @Column(nullable = false, length = 160)
    private String description;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    /** Conta sugerida para pagar/receber. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "account_id")
    private FinancialAccount account;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private Category category;

    @Column(length = 500)
    private String notes;

    /** Repete todo mês: ao pagar, a próxima é criada. */
    @Column(nullable = false)
    private boolean monthly;

    @Column(name = "recurrence_day")
    private Integer recurrenceDay;

    @Column(name = "paid_at")
    private LocalDate paidAt;

    /** Movimentação do pagamento. */
    @Column(name = "transaction_id")
    private UUID transactionId;

    /** A movimentação já existia (veio do extrato, por exemplo): desfazer o pagamento não a exclui. */
    @Column(name = "transaction_linked", nullable = false)
    private boolean transactionLinked;

    /** De quem é, na conta família (null = da casa). */
    @Column(name = "person_id")
    private UUID personId;
}
