package com.devfalco.nummia.investment.b3;

import com.devfalco.nummia.common.exception.BusinessException;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Leitor mínimo de planilhas .xlsx (só valores das células, como texto), sem dependências.
 * Datas vêm como número serial do Excel. Limita o tamanho descompactado contra arquivos hostis.
 */
final class XlsxReader {

    private static final long MAX_ENTRY_BYTES = 20L * 1024 * 1024;
    private static final int MAX_ROWS = 5000;
    private static final int MAX_COLS = 100;

    private XlsxReader() {
    }

    /** Abas na ordem do arquivo: nome -> linhas -> células (posição da coluna). */
    static Map<String, List<List<String>>> read(byte[] file) {
        Map<String, byte[]> parts = unzip(file);
        byte[] workbook = parts.get("xl/workbook.xml");
        if (workbook == null) {
            throw new BusinessException("Este arquivo não é uma planilha .xlsx. Baixe a posição em Excel na Área do Investidor da B3.");
        }
        List<String> shared = sharedStrings(parts.get("xl/sharedStrings.xml"));
        Map<String, String> rels = relationships(parts.get("xl/_rels/workbook.xml.rels"));
        Map<String, List<List<String>>> sheets = new LinkedHashMap<>();
        try {
            XMLStreamReader x = xml(workbook);
            while (x.hasNext()) {
                if (x.next() == XMLStreamConstants.START_ELEMENT && "sheet".equals(x.getLocalName())) {
                    String name = x.getAttributeValue(null, "name");
                    String rid = attr(x, "id");
                    String target = rels.get(rid);
                    if (name == null || target == null) continue;
                    String path = target.startsWith("/") ? target.substring(1) : "xl/" + target;
                    byte[] sheet = parts.get(path);
                    if (sheet != null) sheets.put(name, rows(sheet, shared));
                }
            }
        } catch (XMLStreamException e) {
            throw invalid();
        }
        return sheets;
    }

    private static Map<String, byte[]> unzip(byte[] file) {
        Map<String, byte[]> parts = new HashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(file))) {
            ZipEntry entry;
            int count = 0;
            while ((entry = zip.getNextEntry()) != null) {
                if (++count > 200) throw invalid();
                String name = entry.getName();
                if (!name.endsWith(".xml") && !name.endsWith(".rels")) continue;
                parts.put(name, readLimited(zip));
            }
        } catch (IOException e) {
            throw invalid();
        }
        if (parts.isEmpty()) throw invalid();
        return parts;
    }

    private static byte[] readLimited(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        long total = 0;
        int n;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > MAX_ENTRY_BYTES) throw new BusinessException("A planilha é grande demais.");
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private static List<String> sharedStrings(byte[] content) {
        List<String> strings = new ArrayList<>();
        if (content == null) return strings;
        try {
            XMLStreamReader x = xml(content);
            StringBuilder current = null;
            boolean inText = false;
            while (x.hasNext()) {
                int ev = x.next();
                if (ev == XMLStreamConstants.START_ELEMENT) {
                    if ("si".equals(x.getLocalName())) current = new StringBuilder();
                    else if ("t".equals(x.getLocalName())) inText = true;
                } else if (ev == XMLStreamConstants.CHARACTERS && inText && current != null) {
                    current.append(x.getText());
                } else if (ev == XMLStreamConstants.END_ELEMENT) {
                    if ("t".equals(x.getLocalName())) inText = false;
                    else if ("si".equals(x.getLocalName()) && current != null) {
                        strings.add(current.toString());
                        current = null;
                    }
                }
            }
        } catch (XMLStreamException e) {
            throw invalid();
        }
        return strings;
    }

    private static Map<String, String> relationships(byte[] content) {
        Map<String, String> rels = new HashMap<>();
        if (content == null) return rels;
        try {
            XMLStreamReader x = xml(content);
            while (x.hasNext()) {
                if (x.next() == XMLStreamConstants.START_ELEMENT && "Relationship".equals(x.getLocalName())) {
                    rels.put(x.getAttributeValue(null, "Id"), x.getAttributeValue(null, "Target"));
                }
            }
        } catch (XMLStreamException e) {
            throw invalid();
        }
        return rels;
    }

    private static List<List<String>> rows(byte[] sheet, List<String> shared) {
        List<List<String>> rows = new ArrayList<>();
        try {
            XMLStreamReader x = xml(sheet);
            List<String> row = null;
            int col = 0;
            String type = null;
            StringBuilder value = null;
            while (x.hasNext()) {
                int ev = x.next();
                if (ev == XMLStreamConstants.START_ELEMENT) {
                    switch (x.getLocalName()) {
                        case "row" -> {
                            if (rows.size() >= MAX_ROWS) return rows;
                            row = new ArrayList<>();
                            col = 0;
                        }
                        case "c" -> {
                            String ref = x.getAttributeValue(null, "r");
                            col = ref == null ? (row == null ? 0 : row.size()) : column(ref);
                            type = x.getAttributeValue(null, "t");
                            value = new StringBuilder();
                        }
                        case "v", "t" -> {
                            if (value != null) value.append(x.getElementText());
                        }
                        default -> {
                        }
                    }
                } else if (ev == XMLStreamConstants.END_ELEMENT) {
                    if ("c".equals(x.getLocalName()) && row != null && value != null && col < MAX_COLS) {
                        String v = value.toString();
                        if ("s".equals(type) && !v.isEmpty()) {
                            int idx = Integer.parseInt(v.trim());
                            v = idx >= 0 && idx < shared.size() ? shared.get(idx) : "";
                        }
                        while (row.size() <= col) row.add("");
                        row.set(col, v.trim());
                        value = null;
                    } else if ("row".equals(x.getLocalName()) && row != null) {
                        rows.add(row);
                        row = null;
                    }
                }
            }
        } catch (XMLStreamException | NumberFormatException e) {
            throw invalid();
        }
        return rows;
    }

    /** "C12" -> 2 (base zero). */
    static int column(String ref) {
        int col = 0;
        for (char ch : ref.toCharArray()) {
            if (!Character.isLetter(ch)) break;
            col = col * 26 + (Character.toUpperCase(ch) - 'A' + 1);
        }
        return Math.max(0, col - 1);
    }

    private static String attr(XMLStreamReader x, String localName) {
        for (int i = 0; i < x.getAttributeCount(); i++) {
            if (localName.equals(x.getAttributeLocalName(i))) return x.getAttributeValue(i);
        }
        return null;
    }

    private static XMLStreamReader xml(byte[] content) throws XMLStreamException {
        XMLInputFactory f = XMLInputFactory.newFactory();
        f.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        f.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        return f.createXMLStreamReader(new ByteArrayInputStream(content));
    }

    private static BusinessException invalid() {
        return new BusinessException("Não foi possível ler a planilha. Envie o arquivo .xlsx baixado da Área do Investidor da B3.");
    }
}
