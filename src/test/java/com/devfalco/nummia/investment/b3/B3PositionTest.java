package com.devfalco.nummia.investment.b3;

import com.devfalco.nummia.investment.InvestmentType;
import com.devfalco.nummia.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class B3PositionTest extends IntegrationTest {

    /** Planilha no formato da Área do Investidor (abas e colunas com os nomes da B3, dados fictícios). */
    static byte[] sample() throws Exception {
        Map<String, List<List<Object>>> sheets = new LinkedHashMap<>();
        sheets.put("Acoes", List.of(
                List.of("Produto", "Instituição", "Conta", "Código de Negociação", "CNPJ da Empresa",
                        "Código ISIN / Distribuição", "Tipo", "Escriturador", "Quantidade", "Quantidade Disponível",
                        "Quantidade Indisponível", "Motivo", "Preço de Fechamento", "Valor Atualizado"),
                List.of("ITSA4 - ITAUSA S.A.", "XP INVESTIMENTOS CCTVM S/A", "123", "ITSA4", "61.532.644/0001-15",
                        "BRITSAACNPR7", "PN", "ITAU", 200, 200, 0, "-", 10.7, 2140),
                List.of("", "", "", "", "", "", "", "", "", "", "", "", "Total", 2140)));
        sheets.put("Renda Fixa", List.of(
                List.of("Produto", "Instituição", "Emissor", "Código", "Indexador", "Tipo de regime",
                        "Data de Emissão", "Vencimento", "Quantidade", "Quantidade Disponível",
                        "Quantidade Indisponível", "Motivo", "Contraparte", "Preço Atualizado MTM",
                        "Valor Atualizado MTM", "Preço Atualizado CURVA", "Valor Atualizado CURVA"),
                List.of("CDB - CDB123ABC", "XP INVESTIMENTOS CCTVM S/A", "BANCO XYZ S.A.", "CDB123ABC", "DI",
                        "-", "10/01/2026", "10/01/2028", 5, 5, 0, "-", "-", "-", "-", "1.050,00", "5.250,00")));
        sheets.put("Tesouro Direto", List.of(
                List.of("Produto", "Instituição", "Código ISIN", "Indexador", "Vencimento", "Quantidade",
                        "Quantidade Disponível", "Quantidade Indisponível", "Motivo", "Valor Aplicado",
                        "Valor bruto", "Valor líquido", "Valor Atualizado"),
                List.of("Tesouro Selic 2029", "NU INVEST CORRETORA DE VALORES S.A.", "BRSTNCLF1RU6", "SELIC",
                        47178, 0.3, 0.3, 0, "-", 4500, 5100, 5080, 5100)));
        sheets.put("Empréstimo de Ativos", List.of(List.of("Produto", "Valor"), List.of("X", 10)));
        return xlsx(sheets);
    }

    @Test
    void parsesThePositionSpreadsheet() throws Exception {
        List<B3PositionParser.Position> positions = B3PositionParser.parse(sample());
        assertThat(positions).hasSize(3);

        var stock = positions.get(0);
        assertThat(stock.type()).isEqualTo(InvestmentType.EQUITY);
        assertThat(stock.code()).isEqualTo("ITSA4");
        assertThat(stock.institution()).isEqualTo("XP INVESTIMENTOS CCTVM S/A");
        assertThat(stock.balance()).isEqualByComparingTo("2140");
        assertThat(stock.quantity()).isEqualByComparingTo("200");

        var cdb = positions.get(1);
        assertThat(cdb.name()).isEqualTo("CDB - CDB123ABC - BANCO XYZ S.A.");
        assertThat(cdb.subtype()).isEqualTo("CDB");
        assertThat(cdb.rateType()).isEqualTo("CDI");
        assertThat(cdb.balance()).isEqualByComparingTo("5250");
        assertThat(cdb.dueDate()).isEqualTo(LocalDate.of(2028, 1, 10));

        var treasury = positions.get(2);
        assertThat(treasury.subtype()).isEqualTo("TREASURY");
        assertThat(treasury.investedAmount()).isEqualByComparingTo("4500");
        assertThat(treasury.balance()).isEqualByComparingTo(new BigDecimal("5100"));
        assertThat(treasury.dueDate()).isEqualTo(LocalDate.of(2029, 3, 1));
    }

    @Test
    void importReplacesThePreviousB3Snapshot() throws Exception {
        String token = registerUser();
        postJson(token, "/api/investments", """
                {"name":"Cofrinho","type":"OTHER","balance":100}""").andExpect(status().isCreated());
        for (int round = 0; round < 2; round++) {
            mvc.perform(multipart("/api/investments/import/b3")
                            .file(new MockMultipartFile("file", "posicao.xlsx", "application/octet-stream", sample()))
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.imported").value(3));
        }
        getJson(token, "/api/investments")
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[?(@.source == 'B3')].id", org.hamcrest.Matchers.hasSize(3)));
        getJson(token, "/api/investments/summary")
                .andExpect(jsonPath("$.totalBalance").value(2140 + 5250 + 5100 + 100));

        String list = getJson(token, "/api/investments").andReturn().getResponse().getContentAsString();
        String b3Id = com.jayway.jsonpath.JsonPath.<List<String>>read(list, "$[?(@.source == 'B3')].id").getFirst();
        deleteReq(token, "/api/investments/" + b3Id).andExpect(status().isUnprocessableEntity());

        mvc.perform(multipart("/api/investments/import/b3")
                        .file(new MockMultipartFile("file", "x.csv", "text/csv", "a,b".getBytes(StandardCharsets.UTF_8)))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnprocessableEntity());
    }

    /** Extrato de Movimentação da B3 (operações, não saldo), com dados fictícios. */
    static List<List<Object>> movementSheet() {
        return List.of(
                List.of("Entrada/Saída", "Data", "Movimentação", "Produto", "Instituição", "Quantidade",
                        "Preço unitário", "Valor da Operação"),
                List.of("Credito", "10/12/2026", "Rendimento", "ABCD11 - FUNDO FICTICIO FII", "CORRETORA X", 100, 0.9, 90),
                List.of("Credito", "05/12/2026", "Transferência - Liquidação", "WXYZ3 - EMPRESA FICTICIA S.A.",
                        "CORRETORA X", 50, 20, 1000),
                List.of("Credito", "01/12/2026", "COMPRA / VENDA", "CDB - CDB999 - BANCO FICTICIO", "CORRETORA X", 3000, 1, 3000));
    }

    @Test
    void movementReportIsNotCountedAsInvestments() throws Exception {
        // "Movimentação" contém "acao": antes virava a aba de Ações e somava cada operação como saldo.
        assertThat(B3PositionParser.kind("Movimentação")).isNull();
        assertThat(B3PositionParser.kind("Ações")).isNotNull();
        assertThat(B3PositionParser.kind("Fundo de Investimento")).isNotNull();

        Map<String, List<List<Object>>> onlyMovements = new LinkedHashMap<>();
        onlyMovements.put("Movimentação", movementSheet());
        assertThatThrownBy(() -> B3PositionParser.parse(xlsx(onlyMovements)))
                .hasMessageContaining("Movimentação")
                .hasMessageContaining("Posição");

        // Mesmo com outro nome de aba, a coluna "Valor da Operação" denuncia o extrato.
        Map<String, List<List<Object>>> renamed = new LinkedHashMap<>();
        renamed.put("Acoes", movementSheet());
        assertThatThrownBy(() -> B3PositionParser.parse(xlsx(renamed))).hasMessageContaining("Posição");

        Map<String, List<List<Object>>> mixed = new LinkedHashMap<>();
        mixed.put("Movimentação", movementSheet());
        mixed.put("Acoes", List.of(
                List.of("Produto", "Instituição", "Código de Negociação", "Quantidade", "Valor Atualizado"),
                List.of("WXYZ3 - EMPRESA FICTICIA S.A.", "CORRETORA X", "WXYZ3", 50, 1100)));
        List<B3PositionParser.Position> positions = B3PositionParser.parse(xlsx(mixed));
        assertThat(positions).hasSize(1);
        assertThat(positions.getFirst().balance()).isEqualByComparingTo("1100");
    }

    @Test
    void importingTheMovementReportKeepsThePreviousSnapshot() throws Exception {
        String token = registerUser();
        mvc.perform(multipart("/api/investments/import/b3")
                        .file(new MockMultipartFile("file", "posicao.xlsx", "application/octet-stream", sample()))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        Map<String, List<List<Object>>> onlyMovements = new LinkedHashMap<>();
        onlyMovements.put("Movimentação", movementSheet());
        mvc.perform(multipart("/api/investments/import/b3")
                        .file(new MockMultipartFile("file", "movimentacao.xlsx", "application/octet-stream", xlsx(onlyMovements)))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imported").value(0))
                .andExpect(jsonPath("$.movements").value(3));
        getJson(token, "/api/investments/summary")
                .andExpect(jsonPath("$.totalBalance").value(2140 + 5250 + 5100));

        deleteReq(token, "/api/investments/import/b3").andExpect(status().isNoContent());
        getJson(token, "/api/investments").andExpect(jsonPath("$.length()").value(0));
    }

    /** Monta um .xlsx: textos como inlineStr na primeira aba e sharedStrings nas demais. */
    static byte[] xlsx(Map<String, List<List<Object>>> sheets) throws Exception {
        List<String> shared = new ArrayList<>();
        StringBuilder workbook = new StringBuilder("<?xml version=\"1.0\"?><workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets>");
        StringBuilder rels = new StringBuilder("<?xml version=\"1.0\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            int n = 0;
            for (var sheet : sheets.entrySet()) {
                n++;
                workbook.append("<sheet name=\"").append(sheet.getKey()).append("\" sheetId=\"").append(n)
                        .append("\" r:id=\"rId").append(n).append("\"/>");
                rels.append("<Relationship Id=\"rId").append(n).append("\" Type=\"worksheet\" Target=\"worksheets/sheet")
                        .append(n).append(".xml\"/>");
                StringBuilder xml = new StringBuilder("<?xml version=\"1.0\"?><worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>");
                int r = 0;
                for (List<Object> row : sheet.getValue()) {
                    r++;
                    xml.append("<row r=\"").append(r).append("\">");
                    for (int c = 0; c < row.size(); c++) {
                        Object v = row.get(c);
                        String ref = (char) ('A' + c) + String.valueOf(r);
                        if (v instanceof Number) {
                            xml.append("<c r=\"").append(ref).append("\"><v>").append(v).append("</v></c>");
                        } else if (n == 1) {
                            xml.append("<c r=\"").append(ref).append("\" t=\"inlineStr\"><is><t>").append(v).append("</t></is></c>");
                        } else {
                            shared.add(v.toString());
                            xml.append("<c r=\"").append(ref).append("\" t=\"s\"><v>").append(shared.size() - 1).append("</v></c>");
                        }
                    }
                    xml.append("</row>");
                }
                xml.append("</sheetData></worksheet>");
                put(zip, "xl/worksheets/sheet" + n + ".xml", xml.toString());
            }
            put(zip, "xl/workbook.xml", workbook.append("</sheets></workbook>").toString());
            put(zip, "xl/_rels/workbook.xml.rels", rels.append("</Relationships>").toString());
            StringBuilder ss = new StringBuilder("<?xml version=\"1.0\"?><sst xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">");
            for (String s : shared) ss.append("<si><t>").append(s).append("</t></si>");
            put(zip, "xl/sharedStrings.xml", ss.append("</sst>").toString());
        }
        return out.toByteArray();
    }

    private static void put(ZipOutputStream zip, String name, String content) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
