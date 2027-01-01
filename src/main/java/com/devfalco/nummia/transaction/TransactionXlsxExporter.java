package com.devfalco.nummia.transaction;

import com.devfalco.nummia.transaction.XlsxWriter.Style;
import com.devfalco.nummia.transaction.dto.TransactionFilter;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * Planilha .xlsx das movimentações, para abrir no Excel ou no Google Planilhas: a aba
 * "Movimentações" traz os totais e a lista com filtro; a aba "Resumo", os gastos por categoria.
 *
 * <p>Os totais seguem os do app: transferências, dinheiro próprio e receita de investimentos ("Fora dos totais") não contam.
 * São fórmulas, então acompanham o que a pessoa mudar na planilha.
 */
final class TransactionXlsxExporter {

    private static final Locale PT_BR = Locale.forLanguageTag("pt-BR");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM 'de' yyyy", PT_BR);

    private static final String LIST = "Movimentações";
    private static final String SUMMARY = "Resumo";
    private static final String INCOME = "Receita";
    private static final String EXPENSE = "Despesa";

    private static final int HEADER_ROW = 7;
    private static final int FIRST_ROW = HEADER_ROW + 1;
    private static final int BAR_SIZE = 25;

    /** Uma coluna de texto da lista: título, largura máxima e conteúdo. */
    private record Column(String title, int maxWidth, Function<Transaction, String> value) {
        int width(List<Transaction> list) {
            int longest = list.stream().map(value).mapToInt(v -> v == null ? 0 : v.length()).max().orElse(0);
            return Math.clamp(Math.max(longest, title.length() + 2) + 3, 12, maxWidth);
        }
    }

    private TransactionXlsxExporter() {
    }

    static byte[] export(List<Transaction> list, Map<UUID, String> people, TransactionFilter filter, LocalDate today) {
        XlsxWriter x = new XlsxWriter();
        String subtitle = period(filter) + " · " + list.size() + (list.size() == 1 ? " movimentação" : " movimentações")
                + (filtered(filter) ? " (lista filtrada)" : "") + " · gerado em " + today.format(DATE);
        writeList(x, list, people, subtitle);
        writeSummary(x, list, subtitle);
        return x.finish();
    }

    private static void writeList(XlsxWriter x, List<Transaction> list, Map<UUID, String> people, String subtitle) {
        // Data, estas quatro e Valor aparecem sempre; as de "extra", só quando têm o que mostrar.
        List<Column> main = List.of(
                new Column("Descrição", 50, Transaction::getDescription),
                new Column("Categoria", 30, TransactionXlsxExporter::category),
                new Column("Tipo", 18, TransactionXlsxExporter::type),
                new Column("Conta", 30, t -> t.getAccount().getName()));
        List<Column> extra = new ArrayList<>();
        if (list.stream().anyMatch(t -> t.getDestinationAccount() != null)) {
            extra.add(new Column("Conta de destino", 30,
                    t -> t.getDestinationAccount() != null ? t.getDestinationAccount().getName() : ""));
        }
        if (!people.isEmpty()) {
            extra.add(new Column("De quem", 25,
                    t -> t.getPersonId() == null ? "Da casa" : people.get(t.getPersonId())));
        }
        if (list.stream().anyMatch(Transaction::isRecurring)) {
            extra.add(new Column("Recorrente", 14, t -> t.isRecurring() ? "Sim" : ""));
        }
        if (list.stream().anyMatch(t -> t.getNotes() != null && !t.getNotes().isBlank())) {
            extra.add(new Column("Observações", 60,
                    t -> t.getNotes() == null ? "" : t.getNotes().replaceAll("\\s+", " ").trim()));
        }
        int amountCol = main.size() + 1;
        int columns = amountCol + 1 + extra.size();

        List<Integer> widths = new ArrayList<>(List.of(13));
        main.forEach(c -> widths.add(c.width(list)));
        widths.add(18);
        extra.forEach(c -> widths.add(c.width(list)));

        x.startSheet(LIST, widths, HEADER_ROW);
        title(x, "Nummia · Movimentações", subtitle, columns);
        cards(x, list);
        x.blankRow(10);

        x.startRow(24);
        x.text(0, "Data", Style.HEADER);
        for (int i = 0; i < main.size(); i++) x.text(i + 1, main.get(i).title(), Style.HEADER);
        x.text(amountCol, "Valor", Style.HEADER_RIGHT);
        for (int i = 0; i < extra.size(); i++) x.text(amountCol + 1 + i, extra.get(i).title(), Style.HEADER);
        x.endRow();

        for (Transaction t : list) {
            x.startRow(20);
            x.date(0, t.getDate(), Style.DATE);
            for (int i = 0; i < main.size(); i++) {
                x.text(i + 1, main.get(i).value().apply(t), i == 0 ? Style.TEXT : Style.TEXT_MUTED);
            }
            x.number(amountCol, signed(t), amountStyle(t));
            for (int i = 0; i < extra.size(); i++) {
                x.text(amountCol + 1 + i, extra.get(i).value().apply(t), Style.TEXT_MUTED);
            }
            x.endRow();
        }
        if (list.isEmpty()) {
            x.startRow(24);
            x.text(0, "Nenhuma movimentação neste período.", Style.SUBTITLE);
            x.endRow();
        } else {
            x.filter(HEADER_ROW, columns);
        }
        x.endSheet();
    }

    /** Receitas, despesas e resultado, em pares de colunas (A:B, C:D e E:F). */
    private static void cards(XlsxWriter x, List<Transaction> list) {
        String[] labels = {"Receitas", "Despesas", "Resultado"};
        x.startRow(20);
        for (int i = 0; i < 3; i++) {
            x.text(i * 2, labels[i], Style.CARD_LABEL);
            x.blank(i * 2 + 1, Style.CARD_LABEL);
            x.merge(i * 2, i * 2 + 1);
        }
        x.endRow();

        BigDecimal income = total(list, INCOME);
        BigDecimal expense = total(list, EXPENSE);
        String types = range("D", list.size());
        String amounts = range("F", list.size());
        int row = x.startRow(28);
        x.formula(0, "SUMIFS(" + amounts + "," + types + ",\"" + INCOME + "\")", income, Style.CARD_INCOME);
        x.blank(1, Style.CARD_INCOME);
        x.merge(0, 1);
        // 0-SOMA, e não -SOMA, para não mostrar "-R$ 0,00".
        x.formula(2, "0-SUMIFS(" + amounts + "," + types + ",\"" + EXPENSE + "\")", expense, Style.CARD_EXPENSE);
        x.blank(3, Style.CARD_EXPENSE);
        x.merge(2, 3);
        x.formula(4, "A" + row + "-C" + row, income.subtract(expense), Style.CARD_RESULT);
        x.blank(5, Style.CARD_RESULT);
        x.merge(4, 5);
        x.endRow();
    }

    private static void writeSummary(XlsxWriter x, List<Transaction> list, String subtitle) {
        x.startSheet(SUMMARY, List.of(32, 18, 12, 36), 0);
        title(x, "Nummia · Resumo por categoria", subtitle, 4);
        categories(x, list, EXPENSE, "Despesas por categoria", Style.MONEY_EXPENSE, Style.BAR_EXPENSE);
        x.blankRow(18);
        categories(x, list, INCOME, "Receitas por categoria", Style.MONEY_INCOME, Style.BAR_INCOME);
        x.blankRow(18);
        x.startRow(20);
        x.text(0, "Transferências e o que está como \"Fora dos totais\" não entram nas receitas nem nas despesas.",
                Style.SUBTITLE);
        x.endRow();
        x.endSheet();
    }

    private static void categories(XlsxWriter x, List<Transaction> list, String type, String title,
                                   Style moneyStyle, Style barStyle) {
        // SOMASES não diferencia maiúsculas: "Lazer" e "lazer" viram uma linha só.
        Map<String, String> names = new HashMap<>();
        Map<String, BigDecimal> totals = new HashMap<>();
        for (Transaction t : list) {
            if (!type(t).equals(type)) continue;
            String key = category(t).toLowerCase(PT_BR);
            names.putIfAbsent(key, category(t));
            totals.merge(key, t.getAmount(), BigDecimal::add);
        }
        x.startRow(24);
        x.text(0, title, Style.SECTION);
        x.endRow();
        if (totals.isEmpty()) {
            x.startRow(20);
            x.text(0, "Nada neste período.", Style.SUBTITLE);
            x.endRow();
            return;
        }
        int header = x.startRow(24);
        x.text(0, "Categoria", Style.HEADER);
        x.text(1, "Total", Style.HEADER_RIGHT);
        x.text(2, "% do total", Style.HEADER_RIGHT);
        x.blank(3, Style.HEADER);
        x.endRow();

        int first = header + 1;
        int last = header + totals.size();
        BigDecimal sum = totals.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        String sheet = XlsxWriter.ref(LIST);
        String sign = type.equals(EXPENSE) ? "0-" : "";
        totals.entrySet().stream()
                .sorted(Map.Entry.<String, BigDecimal>comparingByValue(Comparator.reverseOrder())
                        .thenComparing(Map.Entry.comparingByKey()))
                .forEach(e -> {
                    String name = names.get(e.getKey());
                    int row = x.startRow(20);
                    x.text(0, name, Style.TEXT);
                    if (matchable(name)) {
                        x.formula(1, sign + "SUMIFS(" + sheet + range("F", list.size()) + "," + sheet
                                + range("D", list.size()) + ",\"" + type + "\"," + sheet + range("C", list.size())
                                + ",A" + row + ")", e.getValue(), moneyStyle);
                    } else {
                        x.number(1, e.getValue(), moneyStyle);
                    }
                    BigDecimal share = e.getValue().divide(sum, 6, RoundingMode.HALF_UP);
                    x.formula(2, "IF(SUM(B$" + first + ":B$" + last + ")=0,0,B" + row + "/SUM(B$" + first + ":B$" + last
                            + "))", share, Style.PERCENT);
                    // Barra feita de texto: o Google Planilhas ignora as barras de dados do Excel.
                    int bar = share.multiply(BigDecimal.valueOf(BAR_SIZE)).setScale(0, RoundingMode.HALF_UP).intValue();
                    x.formula(3, "REPT(\"█\",MAX(0,ROUND(C" + row + "*" + BAR_SIZE + ",0)))", "█".repeat(bar), barStyle);
                    x.endRow();
                });
    }

    /** SOMASES trata * ? ~ e = &lt; &gt; no começo como operadores; esses nomes levam o valor pronto. */
    private static boolean matchable(String name) {
        return !name.isBlank() && !name.matches("(?s)[=<>].*|.*[*?~].*");
    }

    private static void title(XlsxWriter x, String title, String subtitle, int columns) {
        x.startRow(34);
        x.text(0, title, Style.TITLE);
        for (int i = 1; i < columns; i++) x.blank(i, Style.TITLE);
        x.endRow();
        x.startRow(22);
        x.text(0, subtitle, Style.SUBTITLE);
        x.endRow();
        x.blankRow(8);
    }

    private static String range(String column, int rows) {
        return "$" + column + "$" + FIRST_ROW + ":$" + column + "$" + (FIRST_ROW + Math.max(rows, 1) - 1);
    }

    private static BigDecimal total(List<Transaction> list, String type) {
        return list.stream().filter(t -> type(t).equals(type)).map(Transaction::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal signed(Transaction t) {
        return t.getType() == TransactionType.EXPENSE ? t.getAmount().negate() : t.getAmount();
    }

    private static Style amountStyle(Transaction t) {
        return switch (type(t)) {
            case INCOME -> Style.MONEY_INCOME;
            case EXPENSE -> Style.MONEY_EXPENSE;
            default -> Style.MONEY;
        };
    }

    private static String category(Transaction t) {
        return t.getCategory() != null ? t.getCategory().getName() : "";
    }

    private static String type(Transaction t) {
        if (t.getType() == TransactionType.TRANSFER) return "Transferência";
        if (t.isOutsideTotals()) return "Fora dos totais"; // o mesmo nome da lista do app
        return t.getType() == TransactionType.INCOME ? INCOME : EXPENSE;
    }

    private static boolean filtered(TransactionFilter f) {
        return f.type() != null || f.accountId() != null || f.categoryId() != null || !f.person().all()
                || (f.search() != null && !f.search().isBlank());
    }

    private static String period(TransactionFilter f) {
        LocalDate from = f.from();
        LocalDate to = f.to();
        if (from == null && to == null) return "Todo o período";
        if (from == null) return "Até " + to.format(DATE);
        if (to == null) return "Desde " + from.format(DATE);
        YearMonth month = YearMonth.from(from);
        if (from.equals(month.atDay(1)) && to.equals(month.atEndOfMonth())) {
            String name = month.format(MONTH);
            return name.substring(0, 1).toUpperCase(PT_BR) + name.substring(1);
        }
        return from.format(DATE) + " a " + to.format(DATE);
    }
}
