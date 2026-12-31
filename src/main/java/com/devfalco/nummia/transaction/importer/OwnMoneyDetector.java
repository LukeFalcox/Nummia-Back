package com.devfalco.nummia.transaction.importer;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Reconhece o dinheiro que só mudou de lugar: aplicação, resgate, criptomoedas, transferência entre
 * contas da própria pessoa (para a corretora, por exemplo) e crédito do cartão que virou saldo na
 * conta. Não é receita nem despesa.
 */
public final class OwnMoneyDetector {

    public enum Reason { INVESTMENT, OWN_TRANSFER, CARD_CREDIT }

    private static final Pattern TRANSFER = Pattern.compile("\\b(pix|transferencia|transf|ted|doc|tef)\\b");
    /** Conta em corretora ou distribuidora, que é de investimento e costuma ser da mesma pessoa. */
    private static final Pattern BROKER = Pattern.compile("\\b(corretora|cctvm|ctvm|dtvm|distribuidora de titulos)\\b");
    /**
     * CNPJ na outra ponta é uma empresa, mesmo com o nome da pessoa (MEI): o que ela paga à pessoa é
     * receita, e o que recebe é pagamento.
     */
    private static final Pattern COMPANY = Pattern.compile("\\b\\d{2}\\.?\\d{3}\\.?\\d{3}/\\d{4}-?\\d{2}\\b"
            // Razão social de MEI: começa pela raiz do CNPJ ("12.345.678 ANA SOUZA").
            + "|(?<![\\d.])\\d{2}\\.\\d{3}\\.\\d{3}(?![\\d./-])");
    /** Extrato da corretora: compra e venda de ativos. Rendimentos e dividendos são receita. */
    private static final Pattern TRADE = Pattern.compile(
            "\\b(operacoes em bolsa|(compra|venda) (de )?tesouro direto|resgate de renda variavel)\\b");
    private static final String CRYPTO = " de (criptomoedas?|criptoativos?|cripto|bitcoin)\\b";
    private static final Pattern CRYPTO_BUY = Pattern.compile("\\bcompra" + CRYPTO);
    private static final Pattern CRYPTO_SELL = Pattern.compile("\\bvenda" + CRYPTO);
    /** "Pix no crédito": o cartão põe dinheiro na conta. É dívida na fatura, não receita. */
    private static final Pattern CARD_CREDIT = Pattern.compile("\\bvalor adicionado\\b.*\\bcartao de credito\\b");
    private static final Set<String> PARTICLES = Set.of("de", "da", "do", "das", "dos", "e");

    private final List<String> nameWords;

    /** @param personName nome no cadastro de quem é o lançamento */
    public OwnMoneyDetector(String personName) {
        this.nameWords = words(personName).filter(w -> w.length() >= 2 && !PARTICLES.contains(w)).distinct().toList();
    }

    /** @param outgoing true = saiu da conta; false = entrou */
    public Reason detect(String description, boolean outgoing) {
        if (InvestmentMovementDetector.product(description, outgoing) != null) return Reason.INVESTMENT;
        String text = StatementParser.normalize(description);
        if (TRADE.matcher(text).find()) return Reason.INVESTMENT;
        if ((outgoing ? CRYPTO_BUY : CRYPTO_SELL).matcher(text).find()) return Reason.INVESTMENT;
        if (!outgoing && CARD_CREDIT.matcher(text).find()) return Reason.CARD_CREDIT;
        return isOwnTransfer(text) ? Reason.OWN_TRANSFER : null;
    }

    /** Pix, TED ou transferência, para qualquer pessoa. */
    static boolean isTransfer(String description) {
        String text = StatementParser.normalize(description);
        return TRANSFER.matcher(text).find() || text.contains("retirada em c/c");
    }

    static boolean isCompany(String description) {
        return COMPANY.matcher(StatementParser.normalize(description)).find();
    }

    /** "Pix no crédito" visto na conta. */
    static boolean isCardCredit(String description) {
        return CARD_CREDIT.matcher(StatementParser.normalize(description)).find();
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
