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
    /** Conta em corretora ou distribuidora, que é de investimento e costuma ser da mesma pessoa. */
    private static final Pattern BROKER = Pattern.compile("\\b(corretora|cctvm|ctvm|dtvm|distribuidora de titulos)\\b");
    /**
     * CNPJ na outra ponta é uma empresa, mesmo com o nome da pessoa (MEI): o que ela paga à pessoa é
     * receita, e o que recebe é pagamento.
     */
    private static final Pattern COMPANY = Pattern.compile("\\b\\d{2}\\.?\\d{3}\\.?\\d{3}/\\d{4}-?\\d{2}\\b");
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
     * A outra ponta é uma corretora ou traz o nome inteiro do cadastro. Um nome só ("Ana") é comum
     * demais para valer sozinho.
     */
    private boolean isOwnTransfer(String text) {
        if (!TRANSFER.matcher(text).find() || COMPANY.matcher(text).find()) return false;
        if (BROKER.matcher(text).find()) return true;
        return nameWords.size() >= 2 && words(text).collect(Collectors.toSet()).containsAll(nameWords);
    }

    private static java.util.stream.Stream<String> words(String value) {
        return Arrays.stream(StatementParser.normalize(value).split("[^a-z0-9]+")).filter(w -> !w.isEmpty());
    }
}
