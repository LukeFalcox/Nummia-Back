package com.devfalco.nummia.transaction.importer;

import com.devfalco.nummia.transaction.SimilarDescription;
import com.devfalco.nummia.transaction.Transaction;
import com.devfalco.nummia.transaction.TransactionType;

import java.math.BigDecimal;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Acha, entre as movimentações que já estão na conta, a que corresponde a cada lançamento do banco,
 * para não repetir o que veio de um arquivo OFX/CSV ou foi digitado. Cada movimentação serve a um
 * lançamento só.
 */
final class BankFeedMatcher {

    private static final int SIMILAR_DAYS = 3;
    /** A recorrente é lançada no dia previsto, que pode não ser o da cobrança. */
    static final int RECURRING_DAYS = 7;
    static final int BILL_DAYS = 3;
    private static final int TRANSFER_DAYS = 2;
    static final int PAYMENT_DAYS = 5;

    private final UUID accountId;
    private final List<Transaction> free;
    private final Set<UUID> billPayments;

    BankFeedMatcher(UUID accountId, List<Transaction> existing) {
        this(accountId, existing, Set.of());
    }

    /**
     * @param billPayments movimentações criadas ao marcar uma conta como paga. A pessoa disse que pagou
     *                     aquele valor: o banco pode chamar de outro nome ("Aluguel" e "Pix - Fulano")
     */
    BankFeedMatcher(UUID accountId, List<Transaction> existing, Set<UUID> billPayments) {
        this.accountId = accountId;
        this.billPayments = billPayments;
        this.free = new ArrayList<>(existing);
    }

    /**
     * Primeiro o mesmo dia e valor com descrição parecida, depois só dia e valor, e por fim dias
     * próximos. Passar por todos os lançamentos em cada etapa evita que um "roube" o par exato do outro.
     *
     * @param payments ids dos lançamentos que são pagamento de fatura
     */
    Map<String, Transaction> match(List<BankFeedRow> rows, Set<String> payments) {
        Map<String, Transaction> found = new HashMap<>();
        for (int step = 0; step < 3; step++) {
            for (BankFeedRow row : rows) {
                if (found.containsKey(row.id())) continue;
                int current = step;
                free.stream()
                        .filter(t -> signedAmount(t).compareTo(row.amount()) == 0)
                        .filter(t -> switch (current) {
                            case 0 -> days(t, row) == 0 && SimilarDescription.similar(t.getDescription(), row.description());
                            case 1 -> days(t, row) == 0;
                            default -> days(t, row) <= tolerance(t, row, payments);
                        })
                        .min(Comparator.comparingLong(t -> days(t, row)))
                        .ifPresent(t -> {
                            free.remove(t);
                            found.put(row.id(), t);
                        });
            }
        }
        return found;
    }

    private int tolerance(Transaction t, BankFeedRow row, Set<String> payments) {
        if (t.getType() == TransactionType.TRANSFER) return payments.contains(row.id()) ? PAYMENT_DAYS : TRANSFER_DAYS;
        if (!SimilarDescription.similar(t.getDescription(), row.description())) return billPayments.contains(t.getId()) ? BILL_DAYS : 0;
        return t.isRecurring() ? RECURRING_DAYS : SIMILAR_DAYS;
    }

    private static long days(Transaction t, BankFeedRow row) {
        return Math.abs(ChronoUnit.DAYS.between(t.getDate(), row.date()));
    }

    /** Valor visto desta conta: positivo = entrou. */
    private BigDecimal signedAmount(Transaction t) {
        boolean in = t.getType() == TransactionType.INCOME
                || t.getType() == TransactionType.TRANSFER && !t.getAccount().getId().equals(accountId);
        return in ? t.getAmount() : t.getAmount().negate();
    }
}
