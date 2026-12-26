package com.devfalco.nummia.transaction.importer;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Reconhece o dinheiro que só mudou de lugar: aplicação, resgate e transferência entre contas da
 * própria pessoa (para a corretora, por exemplo). Não é receita nem despesa.
 */
public final class OwnMoneyDetector {

    public enum Reason { INVESTMENT, OWN_TRANSFER }

    private static final Pattern TRANSFER = Pattern.compile("\\b(pix|transferencia|transf|ted|doc|tef)\\b");
    private static final Pattern BROKER = Pattern.compile(
            "\\b(xp|rico|clear|btg|nuinvest|toro|avenue|genial|orama|warren|corretora|cctvm|ctvm|dtvm|investimentos?)\\b");
    private static final Set<String> PARTICLES = Set.of("de", "da", "do", "das", "dos", "e");

    private final List<String> nameWords;

    /** @param personName nome no cadastro de quem é o lançamento */
    public OwnMoneyDetector(String personName) {
        this.nameWords = words(personName).filter(w -> w.length() >= 2 && !PARTICLES.contains(w)).distinct().toList();
    }

    /** @param outgoing true = saiu da conta; false = entrou */
    public Reason detect(String description, boolean outgoing) {
        if (InvestmentMovementDetector.product(description, outgoing) != null) return Reason.INVESTMENT;
        return isOwnTransfer(StatementParser.normalize(description)) ? Reason.OWN_TRANSFER : null;
    }

    /**
     * O nome inteiro do cadastro precisa estar na descrição. Um nome só ("Ana") é comum demais: aí
     * só vale se a outra ponta for uma corretora.
     */
    private boolean isOwnTransfer(String text) {
        if (nameWords.isEmpty() || !TRANSFER.matcher(text).find()) return false;
        Set<String> present = words(text).collect(Collectors.toSet());
        if (!present.containsAll(nameWords)) return false;
        return nameWords.size() >= 2 || BROKER.matcher(text).find();
    }

    private static java.util.stream.Stream<String> words(String value) {
        return Arrays.stream(StatementParser.normalize(value).split("[^a-z0-9]+")).filter(w -> !w.isEmpty());
    }
}
