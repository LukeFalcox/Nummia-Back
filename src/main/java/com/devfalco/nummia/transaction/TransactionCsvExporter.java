package com.devfalco.nummia.transaction;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Gera o CSV das movimentações no formato que o Excel e o Google Planilhas em português abrem
 * direto: separador ";", vírgula decimal, datas dd/MM/aaaa e UTF-8 com BOM.
 */
final class TransactionCsvExporter {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String HEADER =
            "Data;Descrição;Tipo;Categoria;Conta;Conta de destino;Valor;Recorrente;Observações";
    /** Só na conta família, com mais de uma pessoa. */
    private static final String PERSON_HEADER = ";De quem";

    /** Aplicação, resgate, transferência para si ou receita de investimentos: não entra nas receitas nem nas despesas. */
    private static final String OWN_MONEY_HEADER = ";Fora dos totais";

    private TransactionCsvExporter() {
    }

    static byte[] export(List<Transaction> transactions, Map<UUID, String> people) {
        StringBuilder sb = new StringBuilder(HEADER).append(people.isEmpty() ? "" : PERSON_HEADER)
                .append(OWN_MONEY_HEADER).append("\r\n");
        for (Transaction t : transactions) {
            BigDecimal value = t.getType() == TransactionType.EXPENSE ? t.getAmount().negate() : t.getAmount();
            sb.append(t.getDate().format(DATE)).append(';')
                    .append(text(t.getDescription())).append(';')
                    .append(typeName(t.getType())).append(';')
                    .append(text(t.getCategory() != null ? t.getCategory().getName() : "")).append(';')
                    .append(text(t.getAccount().getName())).append(';')
                    .append(text(t.getDestinationAccount() != null ? t.getDestinationAccount().getName() : "")).append(';')
                    .append(value.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString().replace('.', ',')).append(';')
                    .append(t.isRecurring() ? "Sim" : "Não").append(';')
                    .append(text(t.getNotes()));
            if (!people.isEmpty()) {
                sb.append(';').append(text(t.getPersonId() == null ? "Da casa" : people.get(t.getPersonId())));
            }
            sb.append(';').append(t.isOutsideTotals() ? "Sim" : "Não");
            sb.append("\r\n");
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF}); // BOM: acentos corretos no Excel
        out.writeBytes(sb.toString().getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }

    private static String typeName(TransactionType type) {
        return switch (type) {
            case INCOME -> "Receita";
            case EXPENSE -> "Despesa";
            case TRANSFER -> "Transferência";
        };
    }

    /**
     * Texto entre aspas quando precisa. Valores que começam com = + - @ ganham um apóstrofo, para a
     * planilha não executá-los como fórmula (injeção de CSV).
     */
    static String text(String value) {
        if (value == null || value.isEmpty()) return "";
        String v = value;
        char first = v.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
            v = "'" + v;
        }
        if (v.contains(";") || v.contains("\"") || v.contains("\n") || v.contains("\r")) {
            v = "\"" + v.replace("\"", "\"\"") + "\"";
        }
        return v;
    }
}
