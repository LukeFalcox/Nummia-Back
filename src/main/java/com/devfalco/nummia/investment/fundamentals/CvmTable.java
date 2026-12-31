package com.devfalco.nummia.investment.fundamentals;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Lê uma tabela (CSV com ponto e vírgula, ISO-8859-1, sem aspas) de dentro de um .zip da CVM, linha a
 * linha: os balanços passam de 80 MB abertos e a API roda com pouca memória.
 */
final class CvmTable {

    private CvmTable() {
    }

    static final class Row {
        private final Map<String, Integer> columns;
        private final String[] cells;

        private Row(Map<String, Integer> columns, String[] cells) {
            this.columns = columns;
            this.cells = cells;
        }

        /** Texto da coluna; vazio se a coluna não existe ou não foi preenchida. */
        String text(String column) {
            Integer i = columns.get(column);
            return i == null || i >= cells.length ? "" : cells[i].strip();
        }

        /** Número da coluna, ou null se vazio ou inválido. */
        Double number(String column) {
            String text = text(column);
            if (text.isEmpty()) return null;
            try {
                double value = Double.parseDouble(text);
                return Double.isFinite(value) ? value : null;
            } catch (NumberFormatException e) {
                return null;
            }
        }

        double numberOrZero(String column) {
            Double value = number(column);
            return value == null ? 0 : value;
        }

        LocalDate date(String column) {
            try {
                return LocalDate.parse(text(column));
            } catch (DateTimeParseException e) {
                return null;
            }
        }
    }

    /**
     * @param name   parte do nome do arquivo sem o ano (ex.: {@code inf_mensal_fii_geral})
     * @param filter descarta a linha antes de separar as colunas
     */
    static void read(ZipFile zip, String name, Predicate<String> filter, Consumer<Row> consumer) throws IOException {
        ZipEntry entry = zip.stream().filter(e -> e.getName().matches(name + "_\\d{4}\\.csv")).findFirst()
                .orElseThrow(() -> new IOException("a CVM não enviou a tabela " + name));
        try (BufferedReader in = new BufferedReader(
                new InputStreamReader(zip.getInputStream(entry), StandardCharsets.ISO_8859_1))) {
            String header = in.readLine();
            if (header == null) return;
            Map<String, Integer> columns = new HashMap<>();
            String[] names = header.split(";", -1);
            for (int i = 0; i < names.length; i++) columns.put(names[i].strip(), i);
            for (String line = in.readLine(); line != null; line = in.readLine()) {
                if (!line.isBlank() && filter.test(line)) consumer.accept(new Row(columns, line.split(";", -1)));
            }
        }
    }

    static void read(ZipFile zip, String name, Consumer<Row> consumer) throws IOException {
        read(zip, name, line -> true, consumer);
    }
}
