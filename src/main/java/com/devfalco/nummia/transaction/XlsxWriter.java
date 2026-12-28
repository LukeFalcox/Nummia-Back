package com.devfalco.nummia.transaction;

import java.io.BufferedWriter;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Escritor mínimo de planilhas .xlsx, sem dependências (como o leitor da B3). As linhas vão direto
 * para o zip, então uma exportação grande não monta o XML inteiro na memória.
 *
 * <p>Uso: uma aba por vez, linhas e células em ordem. Fórmulas levam também o valor calculado, para
 * aparecer em visualizadores que não calculam (prévia do celular, do e-mail).
 */
final class XlsxWriter {

    private static final String LEFT = "horizontal=\"left\" vertical=\"center\" indent=\"1\"";
    private static final String RIGHT = "horizontal=\"right\" vertical=\"center\" indent=\"1\"";

    /** Estilos da planilha. A posição no enum é o índice em cellXfs. */
    enum Style {
        DEFAULT(0, 0, 0, 0, ""),
        TITLE(1, 2, 0, 0, LEFT),
        SUBTITLE(2, 0, 0, 0, LEFT),
        SECTION(3, 0, 0, 0, LEFT),
        CARD_LABEL(2, 3, 0, 0, LEFT),
        CARD_INCOME(4, 3, 0, 164, LEFT),
        CARD_EXPENSE(5, 3, 0, 164, LEFT),
        CARD_RESULT(6, 3, 0, 164, LEFT),
        HEADER(7, 2, 0, 0, LEFT),
        HEADER_RIGHT(7, 2, 0, 0, RIGHT),
        TEXT(0, 0, 1, 0, LEFT),
        TEXT_MUTED(2, 0, 1, 0, LEFT),
        DATE(0, 0, 1, 165, LEFT),
        MONEY(0, 0, 1, 164, RIGHT),
        MONEY_INCOME(8, 0, 1, 164, RIGHT),
        MONEY_EXPENSE(9, 0, 1, 164, RIGHT),
        PERCENT(2, 0, 1, 166, RIGHT),
        BAR_INCOME(8, 0, 1, 0, LEFT),
        BAR_EXPENSE(9, 0, 1, 0, LEFT);

        final int font;
        final int fill;
        final int border;
        final int format;
        final String alignment;

        Style(int font, int fill, int border, int format, String alignment) {
            this.font = font;
            this.fill = fill;
            this.border = border;
            this.format = format;
            this.alignment = alignment;
        }
    }

    // Mesmas cores do PDF do relatório do mês (Nummia-Front, pdf-document.ts e report-pdf.ts).
    private static final String INK = "FF0F172A";
    private static final String MUTED = "FF5B6776";
    private static final String LINE = "FFDDE4E6";
    private static final String SOFT = "FFF3F7F6";
    private static final String BRAND = "FF047857";
    private static final String INCOME = "FF1F9D63";
    private static final String EXPENSE = "FFD6453F";
    private static final String WHITE = "FFFFFFFF";

    private static final LocalDate EPOCH = LocalDate.of(1899, 12, 30);
    private static final String XML = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n";
    private static final String MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    private static final String REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static final String PACKAGE = "http://schemas.openxmlformats.org/package/2006";

    private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    private final ZipOutputStream zip = new ZipOutputStream(bytes, StandardCharsets.UTF_8);
    private final Writer out = new BufferedWriter(new OutputStreamWriter(zip, StandardCharsets.UTF_8), 16 * 1024);
    private final List<String> sheets = new ArrayList<>();
    private final StringBuilder names = new StringBuilder();
    private final List<String> merges = new ArrayList<>();
    private String filter;
    private int row;

    /** Começa uma aba. {@code frozenRows}: linhas do topo que ficam paradas ao rolar (0 = nenhuma). */
    void startSheet(String name, List<Integer> widths, int frozenRows) {
        sheets.add(name);
        merges.clear();
        filter = null;
        row = 0;
        entry("xl/worksheets/sheet" + sheets.size() + ".xml");
        write(XML + "<worksheet xmlns=\"" + MAIN + "\"><sheetPr><tabColor rgb=\"" + BRAND
                + "\"/><pageSetUpPr fitToPage=\"1\"/></sheetPr><sheetViews><sheetView showGridLines=\"0\""
                + (sheets.size() == 1 ? " tabSelected=\"1\"" : "") + " workbookViewId=\"0\">");
        if (frozenRows > 0) {
            String cell = "A" + (frozenRows + 1);
            write("<pane ySplit=\"" + frozenRows + "\" topLeftCell=\"" + cell
                    + "\" activePane=\"bottomLeft\" state=\"frozen\"/><selection pane=\"bottomLeft\" activeCell=\""
                    + cell + "\" sqref=\"" + cell + "\"/>");
            names.append("<definedName name=\"_xlnm.Print_Titles\" localSheetId=\"").append(sheets.size() - 1)
                    .append("\">").append(escape(ref(name))).append("$").append(frozenRows).append(":$")
                    .append(frozenRows).append("</definedName>");
        }
        write("</sheetView></sheetViews><sheetFormatPr defaultRowHeight=\"18\"/><cols>");
        for (int i = 0; i < widths.size(); i++) {
            write("<col min=\"" + (i + 1) + "\" max=\"" + (i + 1) + "\" width=\"" + widths.get(i)
                    + "\" customWidth=\"1\"/>");
        }
        write("</cols><sheetData>");
    }

    /** Abre uma linha e devolve o número dela (a partir de 1). */
    int startRow(int height) {
        row++;
        write("<row r=\"" + row + "\" ht=\"" + height + "\" customHeight=\"1\">");
        return row;
    }

    void endRow() {
        write("</row>");
    }

    void blankRow(int height) {
        startRow(height);
        endRow();
    }

    void blank(int col, Style style) {
        write("<c r=\"" + column(col) + row + "\" s=\"" + style.ordinal() + "\"/>");
    }

    /** Texto puro: a planilha nunca o interpreta como fórmula, mesmo começando com "=". */
    void text(int col, String value, Style style) {
        if (value == null || value.isEmpty()) {
            blank(col, style);
            return;
        }
        write("<c r=\"" + column(col) + row + "\" s=\"" + style.ordinal()
                + "\" t=\"inlineStr\"><is><t xml:space=\"preserve\">" + escape(value) + "</t></is></c>");
    }

    void date(int col, LocalDate value, Style style) {
        number(col, BigDecimal.valueOf(ChronoUnit.DAYS.between(EPOCH, value)), style);
    }

    void number(int col, BigDecimal value, Style style) {
        write("<c r=\"" + column(col) + row + "\" s=\"" + style.ordinal() + "\"><v>" + value.toPlainString()
                + "</v></c>");
    }

    void formula(int col, String formula, BigDecimal result, Style style) {
        write("<c r=\"" + column(col) + row + "\" s=\"" + style.ordinal() + "\"><f>" + escape(formula) + "</f><v>"
                + result.toPlainString() + "</v></c>");
    }

    void formula(int col, String formula, String result, Style style) {
        write("<c r=\"" + column(col) + row + "\" s=\"" + style.ordinal() + "\" t=\"str\"><f>" + escape(formula)
                + "</f><v>" + escape(result) + "</v></c>");
    }

    /** Junta as colunas {@code from} a {@code to} da linha atual. */
    void merge(int from, int to) {
        merges.add(column(from) + row + ":" + column(to) + row);
    }

    /** Liga o filtro do cabeçalho ({@code headerRow}) até a linha atual. */
    void filter(int headerRow, int columns) {
        filter = "A" + headerRow + ":" + column(columns - 1) + row;
        names.append("<definedName name=\"_xlnm._FilterDatabase\" localSheetId=\"").append(sheets.size() - 1)
                .append("\" hidden=\"1\">").append(escape(ref(sheets.getLast()))).append("$A$").append(headerRow)
                .append(":$").append(column(columns - 1)).append("$").append(row).append("</definedName>");
    }

    void endSheet() {
        write("</sheetData>");
        if (filter != null) write("<autoFilter ref=\"" + filter + "\"/>");
        if (!merges.isEmpty()) {
            write("<mergeCells count=\"" + merges.size() + "\">");
            merges.forEach(m -> write("<mergeCell ref=\"" + m + "\"/>"));
            write("</mergeCells>");
        }
        write("<pageMargins left=\"0.4\" right=\"0.4\" top=\"0.5\" bottom=\"0.5\" header=\"0.3\" footer=\"0.3\"/>"
                + "<pageSetup paperSize=\"9\" orientation=\"landscape\" fitToWidth=\"1\" fitToHeight=\"0\"/></worksheet>");
    }

    byte[] finish() {
        entry("xl/styles.xml");
        write(styles());
        entry("xl/workbook.xml");
        write(XML + "<workbook xmlns=\"" + MAIN + "\" xmlns:r=\"" + REL + "\"><sheets>");
        for (int i = 1; i <= sheets.size(); i++) {
            write("<sheet name=\"" + escape(sheets.get(i - 1)) + "\" sheetId=\"" + i + "\" r:id=\"rId" + i + "\"/>");
        }
        write("</sheets>" + (names.isEmpty() ? "" : "<definedNames>" + names + "</definedNames>")
                + "<calcPr calcId=\"191029\" fullCalcOnLoad=\"1\"/></workbook>");

        entry("xl/_rels/workbook.xml.rels");
        write(XML + "<Relationships xmlns=\"" + PACKAGE + "/relationships\">");
        for (int i = 1; i <= sheets.size(); i++) {
            write("<Relationship Id=\"rId" + i + "\" Type=\"" + REL + "/worksheet\" Target=\"worksheets/sheet" + i
                    + ".xml\"/>");
        }
        write("<Relationship Id=\"rId" + (sheets.size() + 1) + "\" Type=\"" + REL
                + "/styles\" Target=\"styles.xml\"/></Relationships>");

        entry("_rels/.rels");
        write(XML + "<Relationships xmlns=\"" + PACKAGE + "/relationships\"><Relationship Id=\"rId1\" Type=\"" + REL
                + "/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>");

        entry("[Content_Types].xml");
        String type = "application/vnd.openxmlformats-officedocument.spreadsheetml.";
        write(XML + "<Types xmlns=\"" + PACKAGE + "/content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"" + type + "sheet.main+xml\"/>"
                + "<Override PartName=\"/xl/styles.xml\" ContentType=\"" + type + "styles+xml\"/>");
        for (int i = 1; i <= sheets.size(); i++) {
            write("<Override PartName=\"/xl/worksheets/sheet" + i + ".xml\" ContentType=\"" + type
                    + "worksheet+xml\"/>");
        }
        write("</Types>");
        try {
            out.flush();
            zip.closeEntry();
            zip.close();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    private static String styles() {
        StringBuilder s = new StringBuilder(XML).append("<styleSheet xmlns=\"").append(MAIN).append("\">")
                .append("<numFmts count=\"3\">")
                // "_-" é uma folga à direita: o Google Planilhas pode ignorar o recuo do alinhamento.
                .append("<numFmt numFmtId=\"164\" formatCode=\"&quot;R$&quot;\\ #,##0.00_-;\\-&quot;R$&quot;\\ #,##0.00_-\"/>")
                .append("<numFmt numFmtId=\"165\" formatCode=\"dd/mm/yyyy\"/>")
                .append("<numFmt numFmtId=\"166\" formatCode=\"0.0%_-\"/></numFmts>")
                .append("<fonts count=\"10\">")
                .append(font(10, false, INK))      // 0 texto
                .append(font(16, true, WHITE))     // 1 título
                .append(font(10, false, MUTED))    // 2 apoio
                .append(font(12, true, INK))       // 3 seção
                .append(font(14, true, INCOME))    // 4 cartões
                .append(font(14, true, EXPENSE))   // 5
                .append(font(14, true, INK))       // 6
                .append(font(10, true, WHITE))     // 7 cabeçalho
                .append(font(10, true, INCOME))    // 8 valores
                .append(font(10, true, EXPENSE))   // 9
                .append("</fonts><fills count=\"4\"><fill><patternFill patternType=\"none\"/></fill>")
                .append("<fill><patternFill patternType=\"gray125\"/></fill>") // 0 e 1 são reservados pelo formato
                .append(fill(BRAND)).append(fill(SOFT)).append("</fills>")
                .append("<borders count=\"2\"><border><left/><right/><top/><bottom/><diagonal/></border>")
                .append("<border><left/><right/><top/><bottom style=\"thin\"><color rgb=\"").append(LINE)
                .append("\"/></bottom><diagonal/></border></borders>")
                .append("<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>")
                .append("<cellXfs count=\"").append(Style.values().length).append("\">");
        for (Style st : Style.values()) {
            s.append("<xf numFmtId=\"").append(st.format).append("\" fontId=\"").append(st.font)
                    .append("\" fillId=\"").append(st.fill).append("\" borderId=\"").append(st.border)
                    .append("\" xfId=\"0\" applyNumberFormat=\"1\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\"");
            if (st.alignment.isEmpty()) s.append("/>");
            else s.append(" applyAlignment=\"1\"><alignment ").append(st.alignment).append("/></xf>");
        }
        return s.append("</cellXfs><cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/>")
                .append("</cellStyles></styleSheet>").toString();
    }

    private static String font(int size, boolean bold, String color) {
        return "<font>" + (bold ? "<b/>" : "") + "<sz val=\"" + size + "\"/><color rgb=\"" + color
                + "\"/><name val=\"Arial\"/><family val=\"2\"/></font>";
    }

    private static String fill(String color) {
        return "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"" + color
                + "\"/><bgColor indexed=\"64\"/></patternFill></fill>";
    }

    /** Nome da aba pronto para usar em fórmula: {@code 'Movimentações'!}. */
    static String ref(String sheet) {
        return "'" + sheet.replace("'", "''") + "'!";
    }

    /** 0 = A. Só até Z: nenhuma aba daqui chega perto disso. */
    static String column(int index) {
        return String.valueOf((char) ('A' + index));
    }

    /** Escapa o XML e tira caracteres de controle, que deixariam o arquivo inválido. */
    private static String escape(String value) {
        StringBuilder s = new StringBuilder(value.length() + 16);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '&' -> s.append("&amp;");
                case '<' -> s.append("&lt;");
                case '>' -> s.append("&gt;");
                case '"' -> s.append("&quot;");
                default -> {
                    if ((c >= ' ' || c == '\n' || c == '\t') && c != '\uFFFE' && c != '\uFFFF') s.append(c);
                }
            }
        }
        return s.toString();
    }

    private void entry(String name) {
        try {
            out.flush();
            zip.putNextEntry(new ZipEntry(name)); // fecha a entrada anterior
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void write(String s) {
        try {
            out.write(s);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
