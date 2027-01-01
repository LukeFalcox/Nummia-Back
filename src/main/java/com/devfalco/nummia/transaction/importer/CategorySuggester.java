package com.devfalco.nummia.transaction.importer;

import com.devfalco.nummia.category.Category;
import com.devfalco.nummia.category.CategoryType;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Sugere a categoria de um lançamento importado: primeiro pela categoria que o usuário já usou
 * para a mesma descrição; depois por palavras-chave ligadas às categorias padrão; por fim
 * "Outras despesas"/"Outras receitas" (ou a primeira categoria ativa do tipo).
 */
final class CategorySuggester {

    /** Palavra-chave (sem acento, minúscula) → nome da categoria padrão. */
    private static final Map<String, String> KEYWORDS = new LinkedHashMap<>();

    static {
        put("Alimentação", "ifood", "rappi", "restaurante", "lanchonete", "padaria", "mercado", "supermercado",
                "atacadao", "assai", "carrefour", "pao de acucar", "hortifruti", "acougue", "burger", "pizza",
                "mcdonald", "bk ", "subway", "cafe", "zé delivery", "ze delivery");
        put("Transporte", "uber", "99app", "99 ", "cabify", "posto", "combustivel", "gasolina", "shell", "ipiranga",
                "petrobras", "estacionamento", "sem parar", "conectcar", "veloe", "metro", "bilhete unico", "pedagio");
        put("Saúde", "farmacia", "drogaria", "drogasil", "raia", "pague menos", "hospital", "clinica", "laboratorio",
                "unimed", "amil", "hapvida", "odonto", "dentista");
        put("Assinaturas", "netflix", "spotify", "disney", "hbo", "max.com", "prime video", "amazon prime",
                "youtube", "deezer", "apple.com", "google one", "icloud", "globoplay", "paramount", "chatgpt");
        put("Contas e serviços", "energia", "enel", "cemig", "copel", "light", "sabesp", "agua", "vivo", "claro",
                "tim ", "oi ", "internet", "net servicos", "condominio", "iptu", "ipva", "tarifa", "anuidade", "iof");
        put("Moradia", "aluguel", "imobiliaria", "quintoandar", "quinto andar");
        put("Educação", "escola", "faculdade", "universidade", "curso", "udemy", "alura", "livraria");
        put("Lazer", "cinema", "ingresso", "sympla", "steam", "playstation", "xbox", "bar ", "show");
        put("Compras", "amazon", "mercado livre", "mercadolivre", "shopee", "magalu", "magazine luiza", "americanas",
                "aliexpress", "shein", "renner", "riachuelo", "c&a", "decathlon");
        put("Salário", "salario", "folha", "pagamento de salario", "proventos");
        put("Investimentos", "rendimento", "dividendo", "juros sobre capital", "juros s/ capital", "resgate");
    }

    private static void put(String category, String... words) {
        for (String w : words) {
            // sem trim: "99 " e "tim " exigem o espaço para não casar no meio de outra palavra
            String key = java.text.Normalizer.normalize(w, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                    .toLowerCase(java.util.Locale.ROOT);
            KEYWORDS.put(key, category);
        }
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
        String text = " " + StatementParser.normalize(description) + " ";
        for (var entry : KEYWORDS.entrySet()) {
            if (text.contains(entry.getKey())) {
                UUID id = byName.get(type + ":" + StatementParser.normalize(entry.getValue()));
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
