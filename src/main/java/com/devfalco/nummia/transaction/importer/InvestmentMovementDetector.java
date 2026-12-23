package com.devfalco.nummia.transaction.importer;

import com.devfalco.nummia.account.FinancialAccount;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Reconhece no extrato o dinheiro que vai para um investimento ou volta dele ("Aplicação RDB",
 * "Resgate RDB", "Dinheiro guardado" na caixinha...). Esses lançamentos também atualizam o saldo
 * de um investimento na aba Investimentos, com nome como "RDB Nubank".
 */
final class InvestmentMovementDetector {

    private static final Pattern APPLY = Pattern.compile(
            "\\b(aplicacao|aplic|aplicado|aplicada|dinheiro guardado|guardad[oa]|deposito (na|em) caixinha|investimento|invest)\\b");
    private static final Pattern WITHDRAW = Pattern.compile(
            "\\b(resgate|resg|resgatado|resgatada|dinheiro resgatado|retirada (da|de) caixinha)\\b");
    /** "Aplicação" e "Resgate" sozinhos já bastam; "guardado" e "investimento" precisam de um produto. */
    private static final Pattern STRONG = Pattern.compile("\\b(aplicacao|aplic|resgate|resg)\\b");
    /** Pix e compras com "invest" no nome da empresa não são aplicações. */
    private static final Pattern NOT_INVESTMENT = Pattern.compile(
            "\\b(pix|ted|doc|boleto|compra|estorno|rendimento|rendimentos|juros|dividendo|iof|ir|imposto)\\b");

    /** Produto citado na descrição e o nome usado no investimento. */
    private static final Map<Pattern, Product> PRODUCTS = new LinkedHashMap<>();

    record Product(String name, String subtype) {
    }

    static {
        PRODUCTS.put(Pattern.compile("\\brdb\\b"), new Product("RDB", "RDB"));
        PRODUCTS.put(Pattern.compile("\\bcdb\\b"), new Product("CDB", "CDB"));
        PRODUCTS.put(Pattern.compile("\\blci\\b"), new Product("LCI", "LCI"));
        PRODUCTS.put(Pattern.compile("\\blca\\b"), new Product("LCA", "LCA"));
        PRODUCTS.put(Pattern.compile("\\btesouro\\b"), new Product("Tesouro Direto", "TREASURY"));
        PRODUCTS.put(Pattern.compile("\\bpoupanca\\b"), new Product("Poupança", "SAVINGS"));
        PRODUCTS.put(Pattern.compile("\\b(caixinha|cofrinho|porquinho|guardad[oa])\\b"), new Product("Caixinha", "CDB"));
        PRODUCTS.put(Pattern.compile("\\bfundo\\b"), new Product("Fundo", null));
    }

    private final String institution;

    InvestmentMovementDetector(FinancialAccount account) {
        String inst = account.getInstitution();
        this.institution = inst != null && !inst.isBlank() ? inst.trim() : account.getName();
    }

    /** Nome do investimento para este lançamento, ou nulo se não é aplicação nem resgate. */
    String investmentName(StatementParser.Row row) {
        Product product = product(row.description(), row.amount().signum() < 0);
        return product == null ? null : name(product);
    }

    String name(Product product) {
        String full = product.name() + " " + institution;
        return full.length() <= 200 ? full : full.substring(0, 200);
    }

    /**
     * @param outgoing true = saiu da conta (aplicação); false = entrou (resgate)
     */
    static Product product(String description, boolean outgoing) {
        String text = StatementParser.normalize(description);
        if (NOT_INVESTMENT.matcher(text).find()) return null;
        boolean verb = outgoing ? APPLY.matcher(text).find() : WITHDRAW.matcher(text).find();
        if (!verb) return null;
        for (var e : PRODUCTS.entrySet()) {
            if (e.getKey().matcher(text).find()) return e.getValue();
        }
        return STRONG.matcher(text).find() ? new Product("Aplicação", null) : null;
    }
}
