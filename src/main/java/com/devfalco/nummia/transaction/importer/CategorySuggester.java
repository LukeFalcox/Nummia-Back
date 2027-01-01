package com.devfalco.nummia.transaction.importer;

import com.devfalco.nummia.category.Category;
import com.devfalco.nummia.category.CategoryType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Sugere a categoria de um lançamento importado: primeiro pela categoria que o usuário já usou
 * para a mesma descrição; depois por palavras-chave ligadas às categorias padrão; por fim
 * "Outras despesas"/"Outras receitas" (ou a primeira categoria ativa do tipo).
 */
final class CategorySuggester {

    private record Rule(String category, Pattern pattern) {
    }

    /**
     * Categoria padrão → começo das palavras que a indicam (texto sem acento, minúsculo). Sempre no
     * começo da palavra: "posto" não pode casar com "imposto", nem "amil" com "Camila". As mesmas regras
     * estão no front, no Raio-X ({@code features/xray/categorize.ts}): mude nos dois.
     */
    private static final List<Rule> RULES = List.of(
            rule("Assinaturas", "netflix|spotify|disney ?(plus|\\+)?|hbo|max\\.com|prime video|amazon ?prime|youtube"
                    + "|deezer|apple\\.com|google one|icloud|globoplay|paramount|chatgpt|openai|canva|crunchyroll"
                    + "|telecine|premiere|xbox game pass|playstation plus|smart ?fit|gympass|wellhub|totalpass"),
            rule("Compras", "amazon|mercado ?livre|shopee|magalu|magazine luiza|americanas|aliexpress|shein|renner"
                    + "|riachuelo|c&a|decathlon|casas bahia|kabum|leroy"),
            rule("Alimentação", "ifood|ifd|uber ?eats|rappi|aiqfome|ze delivery|restaurante|lanchonete|lanches|padaria"
                    + "|panificadora|(super|hiper|mini)?mercado(?! ?(pago|livre))|atacad|assai|carrefour|pao de acucar"
                    + "|hortifruti|sacolao|acougue|burger|pizz|mcdonald|bk\\b|subway|cafe\\b|cafeteria|sorvet|acai"
                    + "|churrasc|sushi|outback"),
            rule("Transporte", "uber(?!landia|aba)|99 ?(app|pop|taxi|tecnologia)|99 ?\\*|cabify|(auto ?)?posto\\b|combustive"
                    + "|gasolina|shell|ipiranga|petrobras|estacionamento|sem parar|conectcar|veloe|metro\\b"
                    + "|bilhete unico|pedagio|onibus|cptm|sptrans"),
            rule("Saúde", "farmacia|drogaria|drogasil|droga ?raia|raia\\b|pague menos|panvel|hospital|clinica"
                    + "|laboratorio|unimed|amil\\b|hapvida|odonto|dentista|psicolog"),
            rule("Moradia", "aluguel|imobiliaria|quinto ?andar|condominio|financiamento imob"),
            rule("Contas e serviços", "energia|enel\\b|cemig|copel|cpfl|light\\b|neoenergia|equatorial|sabesp|saneamento"
                    + "|agua\\b|vivo\\b|claro\\b|tim\\b|oi\\b|internet|net servicos|iptu|ipva|impostos?\\b|darf\\b|tarifa"
                    + "|anuidade|iof\\b|juros|seguro|comgas"),
            rule("Educação", "escola|colegio|faculdade|universidade|curso|udemy|alura|livraria"),
            rule("Lazer", "cinema|cinemark|ingresso|sympla|steam|playstation|xbox|bar\\b|show\\b|teatro|hotel|airbnb"
                    + "|booking"),
            rule("Salário", "salario|folha\\b|proventos"),
            rule("Investimentos", "rendimento|dividendo|juros (sobre|s/) capital|resgate"));

    private static Rule rule(String category, String words) {
        return new Rule(category, Pattern.compile("\\b(?:" + words + ")"));
    }

    private final Map<CategoryType, List<Category>> byType;
    private final Map<String, UUID> history;
    private final Map<String, UUID> byName = new HashMap<>();

    /**
     * @param categories categorias ativas do usuário
     * @param history    descrição normalizada (tipo:descrição) → categoria usada mais recentemente
     */
    CategorySuggester(List<Category> categories, Map<String, UUID> history) {
        this.byType = Map.of(
                CategoryType.EXPENSE, categories.stream().filter(c -> c.getType() == CategoryType.EXPENSE).toList(),
                CategoryType.INCOME, categories.stream().filter(c -> c.getType() == CategoryType.INCOME).toList());
        this.history = history;
        categories.forEach(c -> byName.put(c.getType() + ":" + StatementParser.normalize(c.getName()), c.getId()));
    }

    static String historyKey(CategoryType type, String description) {
        return type + ":" + StatementParser.normalize(description);
    }

    UUID suggest(CategoryType type, String description) {
        return suggest(type, description, null, null);
    }

    /**
     * @param merchant loja ou pessoa citada na descrição: vale a categoria já usada para ela, mesmo
     *                 com outro texto em volta (o extrato em arquivo e o automático escrevem diferente)
     * @param hint     nome da categoria padrão para quando nada mais servir
     */
    UUID suggest(CategoryType type, String description, String merchant, String hint) {
        UUID used = history.get(historyKey(type, description));
        if (used != null) return used;
        String name = StatementParser.normalize(merchant);
        if (name.length() >= 5) {
            for (var e : history.entrySet()) {
                if (e.getKey().startsWith(type + ":") && e.getKey().contains(name)) return e.getValue();
            }
        }
        String text = StatementParser.normalize(description);
        for (Rule rule : RULES) {
            if (rule.pattern().matcher(text).find()) {
                UUID id = byName.get(type + ":" + StatementParser.normalize(rule.category()));
                if (id != null) return id;
            }
        }
        UUID hinted = hint == null ? null : byName.get(type + ":" + StatementParser.normalize(hint));
        if (hinted != null) return hinted;
        UUID other = byName.get(type + ":" + (type == CategoryType.EXPENSE ? "outras despesas" : "outras receitas"));
        if (other != null) return other;
        List<Category> list = byType.get(type);
        return list.isEmpty() ? null : list.getFirst().getId();
    }
}
