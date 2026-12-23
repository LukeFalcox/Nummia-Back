package com.devfalco.nummia.transaction.importer;

import com.devfalco.nummia.common.exception.BusinessException;

import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lê extratos bancários em OFX ou CSV e devolve os lançamentos. Valor positivo = entrada,
 * negativo = saída.
 *
 * <p>CSV: procura uma linha de cabeçalho com colunas de data, descrição e valor (ou colunas
 * separadas de crédito e débito), com separador vírgula, ponto e vírgula ou tabulação, valores
 * no formato brasileiro (1.234,56) ou internacional (1234.56) e datas dd/MM/aaaa ou aaaa-MM-dd.
 * A fatura do cartão Nubank (date,title,amount) traz compras como valores positivos: o sinal é
 * invertido.
 */
public final class StatementParser {

    public static final int MAX_ROWS = 1000;

    public enum Format { OFX, CSV }

    public record Row(LocalDate date, String description, BigDecimal amount) {
    }

    public record Result(Format format, List<Row> rows, int skipped) {
    }

    private StatementParser() {
    }

    public static Result parse(byte[] content) {
        if (startsWith(content, "%PDF")) {
            throw new BusinessException("Este arquivo é um PDF. No app ou site do banco, escolha exportar o extrato em OFX ou CSV.");
        }
        String text = decode(content);
        if (text.isBlank()) {
            throw new BusinessException("O arquivo está vazio.");
        }
        String head = text.substring(0, Math.min(text.length(), 2000)).toUpperCase(Locale.ROOT);
        Result result = head.contains("<OFX") || head.contains("OFXHEADER") ? parseOfx(text) : parseCsv(text);
        if (result.rows().isEmpty()) {
            throw new BusinessException("Não encontramos lançamentos neste arquivo. Envie o extrato em OFX ou CSV.");
        }
        if (result.rows().size() > MAX_ROWS) {
            throw new BusinessException("O arquivo tem mais de %d lançamentos. Exporte um período menor.".formatted(MAX_ROWS));
        }
        return result;
    }

    private static boolean startsWith(byte[] content, String prefix) {
        byte[] p = prefix.getBytes(StandardCharsets.US_ASCII);
        return content.length >= p.length && Arrays.equals(content, 0, p.length, p, 0, p.length);
    }

    /** UTF-8 quando válido; senão Windows-1252 (comum em OFX e CSV de bancos brasileiros). */
    static String decode(byte[] content) {
        try {
            String s = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(content)).toString();
            return s.startsWith("﻿") ? s.substring(1) : s;
        } catch (CharacterCodingException e) {
            return new String(content, Charset.forName("windows-1252"));
        }
    }

    // ---------- OFX ----------

    private static final Pattern OFX_TRN = Pattern.compile("<STMTTRN>(.*?)(?:</STMTTRN>|(?=<STMTTRN>)|(?=</BANKTRANLIST>))",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static Result parseOfx(String text) {
        List<Row> rows = new ArrayList<>();
        int skipped = 0;
        Matcher m = OFX_TRN.matcher(text);
        while (m.find()) {
            String block = m.group(1);
            String date = ofxTag(block, "DTPOSTED");
            String amount = ofxTag(block, "TRNAMT");
            String memo = ofxTag(block, "MEMO");
            String name = ofxTag(block, "NAME");
            String description = firstNonBlank(memo, name);
            try {
                LocalDate d = LocalDate.parse(date.substring(0, 8), DateTimeFormatter.BASIC_ISO_DATE);
                BigDecimal value = parseAmount(amount);
                if (value.signum() == 0) {
                    skipped++;
                    continue;
                }
                rows.add(new Row(d, cleanDescription(description), value));
            } catch (RuntimeException e) {
                skipped++;
            }
        }
        return new Result(Format.OFX, rows, skipped);
    }

    private static String ofxTag(String block, String tag) {
        Matcher m = Pattern.compile("<" + tag + ">([^<\\r\\n]*)", Pattern.CASE_INSENSITIVE).matcher(block);
        return m.find() ? m.group(1).trim() : "";
    }

    // ---------- CSV ----------

    private static Result parseCsv(String text) {
        String[] lines = text.split("\\r?\\n");
        char sep = detectSeparator(lines);
        for (int i = 0; i < Math.min(lines.length, 30); i++) {
            List<String> header = splitCsv(lines[i], sep);
            Columns cols = Columns.detect(header);
            if (cols != null) {
                return parseCsvRows(lines, i + 1, sep, cols);
            }
        }
        throw new BusinessException(
                "Não reconhecemos as colunas do CSV. O arquivo precisa ter colunas de data, descrição e valor.");
    }

    private static Result parseCsvRows(String[] lines, int start, char sep, Columns cols) {
        List<Row> rows = new ArrayList<>();
        int skipped = 0;
        for (int i = start; i < lines.length; i++) {
            if (lines[i].isBlank()) continue;
            List<String> cells = splitCsv(lines[i], sep);
            try {
                LocalDate date = parseDate(cell(cells, cols.date));
                BigDecimal amount;
                if (cols.amount >= 0) {
                    amount = parseAmount(cell(cells, cols.amount));
                } else {
                    BigDecimal credit = parseAmountOrZero(cell(cells, cols.credit));
                    BigDecimal debit = parseAmountOrZero(cell(cells, cols.debit));
                    amount = credit.abs().subtract(debit.abs());
                }
                if (cols.invertSign) amount = amount.negate();
                String extra = cols.description2 >= 0 ? cell(cells, cols.description2) : "";
                String main = cell(cells, cols.description);
                String description = cleanDescription(
                        extra.isBlank() ? main : main.isBlank() ? extra : main + " - " + extra);
                if (amount.signum() == 0 || description.isEmpty()) {
                    skipped++;
                    continue;
                }
                rows.add(new Row(date, description, amount));
            } catch (RuntimeException e) {
                // linhas de saldo, totais e rodapés
                skipped++;
            }
        }
        return new Result(Format.CSV, rows, skipped);
    }

    private record Columns(int date, int description, int description2, int amount, int credit, int debit, boolean invertSign) {

        static Columns detect(List<String> header) {
            int date = -1, description = -1, description2 = -1, amount = -1, credit = -1, debit = -1;
            List<String> names = header.stream().map(StatementParser::normalize).toList();
            for (int i = 0; i < names.size(); i++) {
                String n = names.get(i);
                if (date < 0 && (n.equals("data") || n.equals("date") || n.startsWith("data ") || n.startsWith("data_")
                        || n.equals("dt") || n.contains("data lancamento") || n.contains("data movimento"))) {
                    date = i;
                } else if ((description < 0 || description2 < 0) && (n.startsWith("descri") || n.startsWith("histor") || n.equals("title")
                        || n.equals("titulo") || n.equals("memo") || n.equals("lancamento") || n.equals("estabelecimento")
                        || n.equals("description") || n.equals("detalhes"))) {
                    // Alguns bancos têm "Histórico" e "Descrição": as duas vão para a descrição.
                    if (description < 0) description = i;
                    else description2 = i;
                } else if (amount < 0 && (n.startsWith("valor") || n.equals("amount") || n.equals("value")
                        || n.equals("quantia"))) {
                    amount = i;
                } else if (credit < 0 && (n.startsWith("credito") || n.startsWith("entrada") || n.equals("credit"))) {
                    credit = i;
                } else if (debit < 0 && (n.startsWith("debito") || n.startsWith("saida") || n.equals("debit"))) {
                    debit = i;
                }
            }
            boolean hasAmount = amount >= 0 || (credit >= 0 && debit >= 0);
            if (date < 0 || description < 0 || !hasAmount) {
                return null;
            }
            // Fatura do cartão Nubank: "date,title,amount" com compras positivas.
            boolean nubankCard = names.size() == 3 && names.get(0).equals("date") && names.get(1).equals("title")
                    && names.get(2).equals("amount");
            return new Columns(date, description, description2, amount, credit, debit, nubankCard);
        }
    }

    private static char detectSeparator(String[] lines) {
        int semicolons = 0, commas = 0, tabs = 0;
        for (int i = 0; i < Math.min(lines.length, 10); i++) {
            for (char c : lines[i].toCharArray()) {
                if (c == ';') semicolons++;
                else if (c == ',') commas++;
                else if (c == '\t') tabs++;
            }
        }
        if (tabs > semicolons && tabs > commas) return '\t';
        return semicolons >= commas ? ';' : ',';
    }

    static List<String> splitCsv(String line, char sep) {
        List<String> cells = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    cur.append('"');
                    i++;
                } else {
                    quoted = !quoted;
                }
            } else if (c == sep && !quoted) {
                cells.add(cur.toString().trim());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        cells.add(cur.toString().trim());
        return cells;
    }

    private static String cell(List<String> cells, int index) {
        return index >= 0 && index < cells.size() ? cells.get(index) : "";
    }

    // ---------- valores e datas ----------

    private static final List<DateTimeFormatter> DATE_FORMATS = List.of(
            DateTimeFormatter.ofPattern("dd/MM/uuuu"),
            DateTimeFormatter.ofPattern("d/M/uuuu"),
            DateTimeFormatter.ofPattern("dd/MM/uu"),
            DateTimeFormatter.ofPattern("uuuu-MM-dd"),
            DateTimeFormatter.ofPattern("dd-MM-uuuu"),
            DateTimeFormatter.ofPattern("dd.MM.uuuu"));

    static LocalDate parseDate(String value) {
        String v = value.trim();
        if (v.length() > 10 && v.charAt(10) == ' ') v = v.substring(0, 10); // "dd/MM/aaaa hh:mm"
        if (v.length() > 10 && v.charAt(10) == 'T') v = v.substring(0, 10);
        for (DateTimeFormatter f : DATE_FORMATS) {
            try {
                return LocalDate.parse(v, f);
            } catch (DateTimeParseException ignored) {
                // tenta o próximo formato
            }
        }
        throw new IllegalArgumentException("Data inválida: " + value);
    }

    /** Aceita "1.234,56", "-1234.56", "R$ 12,30", "(12,30)", "12,30 D" e "12,30-". */
    static BigDecimal parseAmount(String value) {
        String v = value.trim().replace("R$", "").replace(" ", "").replace(" ", "");
        boolean negative = false;
        if (v.startsWith("(") && v.endsWith(")")) {
            negative = true;
            v = v.substring(1, v.length() - 1);
        }
        String upper = v.toUpperCase(Locale.ROOT);
        if (upper.endsWith("D")) {
            negative = true;
            v = v.substring(0, v.length() - 1);
        } else if (upper.endsWith("C")) {
            v = v.substring(0, v.length() - 1);
        }
        if (v.endsWith("-")) {
            negative = true;
            v = v.substring(0, v.length() - 1);
        }
        if (v.startsWith("+")) v = v.substring(1);
        if (v.startsWith("-")) {
            negative = !negative;
            v = v.substring(1);
        }
        if (v.isEmpty() || !v.matches("[0-9.,]+")) {
            throw new IllegalArgumentException("Valor inválido: " + value);
        }
        int comma = v.lastIndexOf(',');
        int dot = v.lastIndexOf('.');
        if (comma > dot) {
            v = v.replace(".", "").replace(',', '.'); // 1.234,56
        } else if (dot > comma && comma >= 0) {
            v = v.replace(",", ""); // 1,234.56
        } else if (dot >= 0 && v.indexOf('.') != dot) {
            v = v.replace(".", ""); // 1.234.567
        } else if (dot >= 0 && v.length() - dot - 1 == 3 && !v.startsWith("0")) {
            v = v.replace(".", ""); // 1.234 (milhar sem centavos)
        }
        BigDecimal amount = new BigDecimal(v);
        return negative ? amount.negate() : amount;
    }

    private static BigDecimal parseAmountOrZero(String value) {
        return value == null || value.isBlank() ? BigDecimal.ZERO : parseAmount(value);
    }

    private static String cleanDescription(String value) {
        String v = value == null ? "" : value.replaceAll("\\s+", " ").trim();
        return v.length() > 160 ? v.substring(0, 160) : v;
    }

    private static String firstNonBlank(String a, String b) {
        return a != null && !a.isBlank() ? a : b;
    }

    /** Minúsculas, sem acentos e sem espaços extras. */
    static String normalize(String value) {
        String n = java.text.Normalizer.normalize(value == null ? "" : value, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT).replaceAll("[\"']", "").replaceAll("\\s+", " ").trim();
    }
}
