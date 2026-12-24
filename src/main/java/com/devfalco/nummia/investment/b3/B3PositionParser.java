package com.devfalco.nummia.investment.b3;

import com.devfalco.nummia.common.exception.BusinessException;
import com.devfalco.nummia.investment.InvestmentType;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Lê a planilha de posição da Área do Investidor da B3 (Extratos > Posição > baixar em Excel).
 * Cada aba é uma classe (Ações, BDR, ETF, Fundo de Investimento, Renda Fixa, Tesouro Direto...)
 * com uma linha de cabeçalho; as colunas são achadas pelo nome, em qualquer ordem.
 * Os investimentos vêm de todas as corretoras e bancos do CPF (XP, Rico, Nu, Inter...).
 */
public final class B3PositionParser {

    public record Position(String name, InvestmentType type, String subtype, String institution, String code,
                           BigDecimal balance, BigDecimal investedAmount, BigDecimal quantity,
                           String rateType, LocalDate dueDate) {
    }

    private static final DateTimeFormatter BR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final LocalDate EXCEL_EPOCH = LocalDate.of(1899, 12, 30);

    private B3PositionParser() {
    }

    public static List<Position> parse(byte[] file) {
        if (file.length < 4 || file[0] != 'P' || file[1] != 'K') {
            throw new BusinessException("Envie a planilha .xlsx baixada da Área do Investidor da B3 (Extratos > Posição).");
        }
        List<Position> positions = new ArrayList<>();
        boolean movementReport = false;
        for (Map.Entry<String, List<List<String>>> sheet : XlsxReader.read(file).entrySet()) {
            if (isMovementReport(sheet.getKey(), sheet.getValue())) {
                movementReport = true;
                continue;
            }
            Kind kind = kind(sheet.getKey());
            if (kind == null) continue;
            parseSheet(kind, sheet.getValue(), positions);
        }
        if (positions.isEmpty() && movementReport) {
            throw new BusinessException("Esta é a planilha de Movimentação (compras, vendas e rendimentos), que não diz quanto você tem hoje. "
                    + "Na Área do Investidor da B3, baixe Extratos > Posição em Excel e envie essa.");
        }
        if (positions.isEmpty()) {
            throw new BusinessException("Não encontramos investimentos nesta planilha. Baixe a posição na Área do Investidor da B3 (Extratos > Posição).");
        }
        return positions;
    }

    private record Kind(InvestmentType type, String subtype) {
    }

    /** Palavras inteiras: "Movimentação" contém "acao", mas não é a aba de Ações. */
    private static boolean has(String text, String regex) {
        return Pattern.compile("\\b(" + regex + ")\\b").matcher(text).find();
    }

    static Kind kind(String sheetName) {
        String s = normalize(sheetName);
        if (has(s, MOVEMENT_SHEETS)) return null;
        if (has(s, "tesouro")) return new Kind(InvestmentType.FIXED_INCOME, "TREASURY");
        if (s.contains("renda fixa")) return new Kind(InvestmentType.FIXED_INCOME, null);
        if (has(s, "imobiliarios?|fii|fiis")) return new Kind(InvestmentType.EQUITY, "REAL_ESTATE_FUND");
        if (has(s, "bdrs?")) return new Kind(InvestmentType.EQUITY, "BDR");
        if (has(s, "etfs?")) return new Kind(InvestmentType.ETF, "ETF");
        if (has(s, "fundos?")) return new Kind(InvestmentType.MUTUAL_FUND, null);
        if (has(s, "acao|acoes")) return new Kind(InvestmentType.EQUITY, "STOCK");
        if (has(s, "coes?")) return new Kind(InvestmentType.COE, "STRUCTURED_NOTE");
        return null; // empréstimo de ativos, opções, termo... ficam de fora
    }

    /** Extratos de Movimentação, Negociação e Eventos listam operações, não o saldo de hoje. */
    private static final String MOVEMENT_SHEETS = "movimentacao|movimentacoes|negociacao|negociacoes|eventos|proventos";

    static boolean isMovementReport(String sheetName, List<List<String>> rows) {
        if (has(normalize(sheetName), MOVEMENT_SHEETS)) return true;
        for (int i = 0; i < Math.min(rows.size(), 30); i++) {
            for (String c : rows.get(i)) {
                String n = normalize(c);
                if (n.equals("entrada/saida") || n.equals("valor da operacao") || n.equals("tipo de movimentacao")) return true;
            }
        }
        return false;
    }

    private static void parseSheet(Kind kind, List<List<String>> rows, List<Position> out) {
        int header = -1;
        for (int i = 0; i < Math.min(rows.size(), 30); i++) {
            if (rows.get(i).stream().anyMatch(c -> normalize(c).equals("produto"))) {
                header = i;
                break;
            }
        }
        if (header < 0) return;
        Columns c = new Columns(rows.get(header));
        int product = c.find("produto");
        // Só colunas de saldo: "valor da operação" e afins são de extrato, não de posição.
        int value = c.find("valor atualizado curva", "valor atualizado", "valor liquido", "valor bruto",
                "valor atualizado mtm", "valor de mercado", "saldo");
        if (product < 0 || value < 0) return;
        int institution = c.find("instituicao");
        int code = c.find("codigo de negociacao");
        if (code < 0) code = c.exact("codigo");
        int quantity = c.find("quantidade");
        int invested = c.find("valor aplicado");
        int indexer = c.find("indexador");
        int due = c.find("vencimento", "data de vencimento");
        int issuer = c.find("emissor");
        for (int r = header + 1; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            String name = cell(row, product);
            if (name.isBlank() || normalize(name).startsWith("total")) continue;
            BigDecimal balance = number(cell(row, value));
            if (balance == null || balance.signum() <= 0) continue;
            String issuerName = cell(row, issuer);
            String display = kind.type() == InvestmentType.FIXED_INCOME && kind.subtype() == null && !issuerName.isBlank()
                    && !normalize(name).contains(normalize(issuerName)) ? name + " - " + issuerName : name;
            out.add(new Position(truncate(display, 200), kind.type(), subtype(kind, name),
                    truncate(blankToNull(cell(row, institution)), 120), truncate(blankToNull(cell(row, code)), 40),
                    money(balance), money(number(cell(row, invested))), quantity(number(cell(row, quantity))),
                    truncate(rateType(cell(row, indexer)), 20), date(cell(row, due))));
        }
    }

    private static String subtype(Kind kind, String productName) {
        if (kind.subtype() != null) return kind.subtype();
        if (kind.type() != InvestmentType.FIXED_INCOME) return null;
        String p = normalize(productName);
        for (String s : List.of("cdb", "lci", "lca", "cri", "cra", "lc", "lf", "lig")) {
            if (p.startsWith(s + " ") || p.startsWith(s + "-") || p.equals(s)) return s.toUpperCase(Locale.ROOT);
        }
        if (p.startsWith("deb")) return "DEBENTURES";
        return null;
    }

    private static String rateType(String indexer) {
        String i = normalize(indexer);
        if (i.contains("di") && !i.contains("ipca")) return "CDI";
        if (i.contains("selic")) return "SELIC";
        if (i.contains("ipca")) return "IPCA";
        if (i.contains("igp")) return "IGPM";
        return null;
    }

    private static final class Columns {
        private final List<String> names;

        Columns(List<String> header) {
            this.names = header.stream().map(B3PositionParser::normalize).toList();
        }

        int exact(String name) {
            return names.indexOf(name);
        }

        /** Primeira coluna cujo nome é igual (ou começa com) um dos candidatos, na ordem dada. */
        int find(String... candidates) {
            for (String cand : candidates) {
                int exact = names.indexOf(cand);
                if (exact >= 0) return exact;
            }
            for (String cand : candidates) {
                for (int i = 0; i < names.size(); i++) {
                    if (names.get(i).startsWith(cand)) return i;
                }
            }
            return -1;
        }
    }

    private static String cell(List<String> row, int idx) {
        return idx < 0 || idx >= row.size() || row.get(idx) == null ? "" : row.get(idx).trim();
    }

    /** "1.234,56", "R$ 1.234,56", "1234.56" (valor numérico da célula) ou "-". */
    static BigDecimal number(String raw) {
        String s = raw.replace("R$", "").replace("\u00a0", "").replace(" ", "").trim();
        if (s.isEmpty() || s.equals("-")) return null;
        if (s.contains(",")) s = s.replace(".", "").replace(",", ".");
        try {
            BigDecimal v = new BigDecimal(s);
            return v.abs().compareTo(new BigDecimal("1e13")) >= 0 ? null : v;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static LocalDate date(String raw) {
        String s = raw.trim();
        if (s.isEmpty() || s.equals("-")) return null;
        try {
            if (s.matches("\\d{2}/\\d{2}/\\d{4}")) return LocalDate.parse(s, BR);
            if (s.matches("\\d{4}-\\d{2}-\\d{2}.*")) return LocalDate.parse(s.substring(0, 10));
            if (s.matches("\\d{4,5}(\\.0+)?")) return EXCEL_EPOCH.plusDays(Long.parseLong(s.replaceAll("\\..*", "")));
        } catch (RuntimeException e) {
            return null;
        }
        return null;
    }

    private static BigDecimal money(BigDecimal v) {
        return v == null ? null : v.setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal quantity(BigDecimal v) {
        return v == null ? null : v.setScale(8, RoundingMode.HALF_UP);
    }

    static String normalize(String value) {
        String n = Normalizer.normalize(value == null ? "" : value, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
