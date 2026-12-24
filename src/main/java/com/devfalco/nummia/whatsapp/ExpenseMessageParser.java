package com.devfalco.nummia.whatsapp;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lê mensagens curtas como "mercado 87", "gastei 32,50 no uber ontem" ou "recebi 500 freela".
 * Só regras, sem IA: o texto não sai do Nummia.
 */
final class ExpenseMessageParser {

    /** Um lançamento lido de uma linha. {@code description} vazia = a pessoa mandou só o valor. */
    record Entry(boolean income, BigDecimal amount, String description, LocalDate date) {
    }

    static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999.99");

    private static final Pattern AMOUNT = Pattern.compile(
            "(?<mark>r\\$)?(?<value>\\d{1,3}(?:\\.\\d{3})+(?:,\\d{1,2})?|\\d+(?:[.,]\\d{1,2})?)(?<unit>reais|real)?");
    private static final Pattern DAY_MONTH = Pattern.compile("(\\d{1,2})/(\\d{1,2})");
    private static final Pattern INSTALLMENTS = Pattern.compile("(?:^|\\s)\\d{1,2}\\s?(?:x|vezes)(?=\\s|$)");

    private static final Set<String> UNITS = Set.of("reais", "real");
    private static final Set<String> INCOME_VERBS = Set.of("recebi", "ganhei", "entrou");
    private static final Set<String> EXPENSE_VERBS = Set.of("gastei", "paguei", "comprei", "gasto");
    private static final Set<String> CONNECTORS = Set.of("no", "na", "nos", "nas", "em", "de", "do", "da", "dos", "das",
            "com", "por", "para", "pra", "pro", "o", "a", "um", "uma");

    private ExpenseMessageParser() {
    }

    /** Compra parcelada ("tênis 300 em 3x"), que ainda precisa ser lançada pelo app. */
    static boolean hasInstallments(String line) {
        return INSTALLMENTS.matcher(normalize(line)).find();
    }

    /** @param today data da mensagem (não a do servidor: a Meta pode entregar com atraso) */
    static Optional<Entry> parse(String line, LocalDate today) {
        String text = line.strip().replaceAll("(?i)r\\$\\s+", "R\\$");
        boolean income = text.startsWith("+");
        if (income || text.startsWith("-")) text = text.substring(1).strip();
        List<String> tokens = new ArrayList<>(Arrays.asList(text.split("\\s+")));

        LocalDate date = today;
        for (int i = 0; i < tokens.size(); i++) {
            LocalDate found = date(tokens.get(i), today);
            if (found != null) {
                date = found;
                tokens.remove(i);
                break;
            }
        }

        int at = amountIndex(tokens);
        if (at < 0) return Optional.empty();
        BigDecimal amount = value(tokens.get(at));
        if (amount.signum() <= 0 || amount.compareTo(MAX_AMOUNT) > 0) return Optional.empty();
        tokens.remove(at);
        if (at < tokens.size() && UNITS.contains(normalize(tokens.get(at)))) tokens.remove(at);

        if (!tokens.isEmpty()) {
            String first = normalize(tokens.getFirst());
            if (INCOME_VERBS.contains(first)) {
                income = true;
                tokens.removeFirst();
            } else if (EXPENSE_VERBS.contains(first)) {
                tokens.removeFirst();
            }
        }
        return Optional.of(new Entry(income, amount, clean(tokens), date));
    }

    /**
     * Separa o nome de uma conta no fim da descrição ("mercado nubank" → conta Nubank, "mercado").
     *
     * @return quantas palavras do fim formam o nome, ou 0
     */
    static int trailingNameWords(String description, String name) {
        String[] words = description.split(" ");
        int size = name.strip().split("\\s+").length;
        // a descrição não pode ser só o nome da conta
        if (words.length <= size) return 0;
        String tail = String.join(" ", Arrays.copyOfRange(words, words.length - size, words.length));
        return normalize(tail).equals(normalize(name)) ? size : 0;
    }

    static String dropTrailingWords(String description, int count) {
        List<String> words = new ArrayList<>(Arrays.asList(description.split(" ")));
        for (int i = 0; i < count; i++) words.removeLast();
        while (words.size() > 1 && Set.of("cartao", "conta").contains(normalize(words.getLast()))) words.removeLast();
        return clean(words);
    }

    static String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }

    /**
     * Qual das palavras é o valor. Com mais de um número ("99 taxi 25", "80 2 pizzas"), vale o que
     * tem cara de dinheiro; depois o do fim; depois o do começo.
     */
    private static int amountIndex(List<String> tokens) {
        List<Integer> numeric = new ArrayList<>();
        for (int i = 0; i < tokens.size(); i++) {
            Matcher m = AMOUNT.matcher(normalize(tokens.get(i)));
            if (!m.matches()) continue;
            boolean unitNext = i + 1 < tokens.size() && UNITS.contains(normalize(tokens.get(i + 1)));
            if (m.group("mark") != null || m.group("unit") != null || unitNext) return i;
            numeric.add(i);
        }
        if (numeric.isEmpty()) return -1;
        if (numeric.size() == 1) return numeric.getFirst();
        for (int i : numeric) {
            if (tokens.get(i).matches(".*[.,]\\d{1,2}")) return i;
        }
        return numeric.getLast() == tokens.size() - 1 ? numeric.getLast() : numeric.getFirst();
    }

    private static BigDecimal value(String token) {
        Matcher m = AMOUNT.matcher(normalize(token));
        if (!m.matches()) throw new IllegalArgumentException(token);
        String v = m.group("value");
        // "1.500" é mil e quinhentos; "87.50" é oitenta e sete e cinquenta
        if (v.contains(",") || v.matches("\\d{1,3}(\\.\\d{3})+")) v = v.replace(".", "").replace(',', '.');
        return new BigDecimal(v);
    }

    private static LocalDate date(String token, LocalDate today) {
        switch (normalize(token)) {
            case "hoje" -> {
                return today;
            }
            case "ontem" -> {
                return today.minusDays(1);
            }
            case "anteontem" -> {
                return today.minusDays(2);
            }
            default -> {
                Matcher m = DAY_MONTH.matcher(token);
                if (!m.matches()) return null;
                try {
                    LocalDate d = LocalDate.of(today.getYear(), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1)));
                    // "28/12" escrito em janeiro é do ano passado
                    return d.isAfter(today) ? d.minusYears(1) : d;
                } catch (DateTimeException e) {
                    return null;
                }
            }
        }
    }

    /** Tira ligações das pontas ("no mercado" → "mercado") e põe a inicial maiúscula. */
    private static String clean(List<String> words) {
        List<String> list = new ArrayList<>(words.stream()
                .map(w -> w.replaceAll("^[,;:.\\-]+|[,;:.\\-]+$", "")).filter(w -> !w.isEmpty()).toList());
        while (!list.isEmpty() && CONNECTORS.contains(normalize(list.getFirst()))) list.removeFirst();
        while (!list.isEmpty() && CONNECTORS.contains(normalize(list.getLast()))) list.removeLast();
        String text = String.join(" ", list);
        if (text.isEmpty()) return text;
        if (text.length() > 160) text = text.substring(0, 160).strip();
        return text.substring(0, 1).toUpperCase(Locale.ROOT) + text.substring(1);
    }
}
