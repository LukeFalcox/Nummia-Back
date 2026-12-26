package com.devfalco.nummia.investment.b3;

import com.devfalco.nummia.common.exception.BusinessException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lê a planilha de Movimentação da Área do Investidor da B3 (Extratos > Movimentação > baixar em
 * Excel). Ela lista operações, não o saldo de hoje: serve para proventos e preço médio.
 */
public final class B3MovementParser {

    public record Movement(LocalDate date, boolean credit, String kind, String product, String ticker,
                           BigDecimal quantity, BigDecimal unitPrice, BigDecimal amount) {
    }

    /** "ITSA4 - ITAUSA", "HGLG11 - ..."; o F do mercado fracionário fica de fora. */
    private static final Pattern TICKER = Pattern.compile("^([A-Z][A-Z0-9]{3}\\d{1,2})F?\\s+-\\s");

    private B3MovementParser() {
    }

    /** As movimentações da planilha; vazio quando o arquivo não é uma planilha de Movimentação. */
    public static List<Movement> parse(byte[] file) {
        List<Movement> out = new ArrayList<>();
        if (file.length < 4 || file[0] != 'P' || file[1] != 'K') return out;
        for (List<List<String>> rows : XlsxReader.read(file).values()) parseSheet(rows, out);
        return out;
    }

    private static void parseSheet(List<List<String>> rows, List<Movement> out) {
        int header = -1;
        List<String> names = List.of();
        for (int i = 0; i < Math.min(rows.size(), 30) && header < 0; i++) {
            names = rows.get(i).stream().map(B3PositionParser::normalize).toList();
            if (names.contains("entrada/saida") && names.contains("movimentacao")) header = i;
        }
        if (header < 0) return;
        int direction = names.indexOf("entrada/saida");
        int date = names.indexOf("data");
        int kind = names.indexOf("movimentacao");
        int product = names.indexOf("produto");
        int quantity = names.indexOf("quantidade");
        int unitPrice = names.indexOf("preco unitario");
        int amount = names.indexOf("valor da operacao");
        if (date < 0 || product < 0 || quantity < 0 || amount < 0) return;
        if (rows.size() >= XlsxReader.MAX_ROWS) {
            throw new BusinessException("A planilha tem movimentações demais. Baixe um período menor por vez (por exemplo, um ano) e envie uma de cada vez: elas se somam.");
        }
        for (List<String> row : rows.subList(header + 1, rows.size())) {
            LocalDate when = B3PositionParser.date(B3PositionParser.cell(row, date));
            String what = B3PositionParser.normalize(B3PositionParser.cell(row, kind));
            String name = B3PositionParser.cell(row, product);
            if (when == null || what.isEmpty() || name.isEmpty()) continue;
            Matcher m = TICKER.matcher(name);
            BigDecimal value = number(row, amount, 2);
            out.add(new Movement(when, B3PositionParser.normalize(B3PositionParser.cell(row, direction)).startsWith("credito"),
                    B3PositionParser.truncate(what, 80), B3PositionParser.truncate(name, 200),
                    m.find() ? m.group(1) : null, number(row, quantity, 8), number(row, unitPrice, 8), value));
        }
    }

    private static BigDecimal number(List<String> row, int column, int scale) {
        BigDecimal v = B3PositionParser.number(B3PositionParser.cell(row, column));
        return v == null ? null : v.setScale(scale, RoundingMode.HALF_UP);
    }
}
