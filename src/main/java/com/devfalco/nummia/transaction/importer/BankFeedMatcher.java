package com.devfalco.nummia.transaction.importer;

import com.devfalco.nummia.transaction.Transaction;
import com.devfalco.nummia.transaction.TransactionType;

import java.math.BigDecimal;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Acha, entre as movimentações que já estão na conta, a que corresponde a cada lançamento do banco,
 * para não repetir o que veio de um arquivo OFX/CSV ou foi digitado. Cada movimentação serve a um
 * lançamento só.
 */
final class BankFeedMatcher {

    /** Palavras de todo extrato, que não dizem de que lançamento se trata. */
    private static final Set<String> GENERIC = Set.of("transferencia", "enviada", "recebida", "enviado", "recebido",
            "pelo", "pela", "para", "pix", "ted", "doc", "compra", "debito", "credito", "cartao", "conta", "banco",
            "agencia", "ltda", "com", "dos", "das", "via");

    private static final int SIMILAR_DAYS = 3;
    /** A recorrente é lançada no dia previsto, que pode não ser o da cobrança. */
    private static final int RECURRING_DAYS = 7;
    private static final int TRANSFER_DAYS = 2;
    static final int PAYMENT_DAYS = 5;

    private final UUID accountId;
    private final List<Transaction> free;

    BankFeedMatcher(UUID accountId, List<Transaction> existing) {
        this.accountId = accountId;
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
                            case 0 -> days(t, row) == 0 && similar(t.getDescription(), row.description());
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

    private static int tolerance(Transaction t, BankFeedRow row, Set<String> payments) {
        if (t.getType() == TransactionType.TRANSFER) return payments.contains(row.id()) ? PAYMENT_DAYS : TRANSFER_DAYS;
        if (!similar(t.getDescription(), row.description())) return 0;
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

    /** Pelo menos metade das palavras da descrição mais curta aparece na outra. */
    static boolean similar(String a, String b) {
        Set<String> x = words(a), y = words(b);
        if (x.isEmpty() || y.isEmpty()) return false;
        long shared = x.stream().filter(y::contains).count();
        return shared * 2 >= Math.min(x.size(), y.size());
    }

    private static Set<String> words(String text) {
        return Arrays.stream(StatementParser.normalize(text).split("[^a-z0-9]+"))
                .filter(w -> w.length() >= 3 && !GENERIC.contains(w) && !w.chars().allMatch(Character::isDigit))
                .collect(Collectors.toSet());
    }
}
