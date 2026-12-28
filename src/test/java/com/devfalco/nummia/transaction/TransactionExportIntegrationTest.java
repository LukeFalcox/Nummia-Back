package com.devfalco.nummia.transaction;

import com.devfalco.nummia.support.IntegrationTest;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TransactionExportIntegrationTest extends IntegrationTest {

    @Test
    void exportsCsvWithFiltersInBrazilianFormat() throws Exception {
        String token = registerUser();
        String account = createAccount(token, "Nubank", "0");
        String food = categoryId(token, "EXPENSE", "Alimentação");
        String salary = categoryId(token, "INCOME", "Salário");
        postJson(token, "/api/transactions", """
                {"type":"EXPENSE","amount":1234.5,"description":"=HYPERLINK(\\"x\\"); jantar","date":"2026-11-03",
                 "accountId":"%s","categoryId":"%s","notes":"linha 1\\nlinha 2"}""".formatted(account, food))
                .andExpect(status().isCreated());
        createTransaction(token, "INCOME", "3500", "2026-11-05", account, salary);
        createTransaction(token, "INCOME", "100", "2026-10-01", account, salary);

        byte[] body = getJson(token, "/api/transactions/export?from=2026-11-01&to=2026-11-30")
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("attachment")))
                .andReturn().getResponse().getContentAsByteArray();

        assertThat(Arrays.copyOf(body, 3)).containsExactly(0xEF, 0xBB, 0xBF);
        String csv = new String(body, 3, body.length - 3, StandardCharsets.UTF_8);
        assertThat(csv).startsWith("Data;Descrição;Tipo;Categoria;Conta;Conta de destino;Valor;Recorrente;Observações;Dinheiro próprio\r\n");
        assertThat(csv).contains("03/11/2026;\"'=HYPERLINK(\"\"x\"\"); jantar\";Despesa;Alimentação;Nubank;;-1234,50;Não;\"linha 1\nlinha 2\";Não\r\n");
        assertThat(csv).contains("05/11/2026;Teste INCOME;Receita;Salário;Nubank;;3500,00;Não;;Não\r\n");
        assertThat(csv).doesNotContain("01/10/2026");
    }

    @Test
    void exportIsPerUser() throws Exception {
        String token = registerUser();
        String account = createAccount(token, "Conta", "0");
        createTransaction(token, "EXPENSE", "10", "2026-11-03", account, categoryId(token, "EXPENSE", "Lazer"));

        byte[] other = getJson(registerUser(), "/api/transactions/export").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(other, StandardCharsets.UTF_8).lines().count()).isEqualTo(1);
    }

    @Test
    void exportsFormattedSpreadsheetWithTheSameTotalsAsTheApp() throws Exception {
        String token = registerUser();
        String account = createAccount(token, "Nubank", "0");
        String other = createAccount(token, "Poupança", "0");
        String food = categoryId(token, "EXPENSE", "Alimentação");
        String leisure = categoryId(token, "EXPENSE", "Lazer");
        String salary = categoryId(token, "INCOME", "Salário");
        postJson(token, "/api/transactions", """
                {"type":"EXPENSE","amount":1234.5,"description":"=1+1 <b> & \\u0001fim","date":"2026-11-03",
                 "accountId":"%s","categoryId":"%s","notes":"linha 1\\nlinha 2"}""".formatted(account, food))
                .andExpect(status().isCreated());
        createTransaction(token, "EXPENSE", "765.5", "2026-11-04", account, leisure);
        createTransaction(token, "INCOME", "3500", "2026-11-05", account, salary);
        createTransaction(token, "INCOME", "100", "2026-10-01", account, salary);
        postJson(token, "/api/transactions", """
                {"type":"TRANSFER","amount":50,"description":"Guardar","date":"2026-11-06",
                 "accountId":"%s","destinationAccountId":"%s"}""".formatted(account, other))
                .andExpect(status().isCreated());
        String applied = createTransaction(token, "EXPENSE", "900", "2026-11-07", account, leisure);
        postJson(token, "/api/transactions/own-money", """
                {"ids":["%s"],"ownMoney":true}""".formatted(applied)).andExpect(status().isOk());

        byte[] body = getJson(token, "/api/transactions/export/xlsx?from=2026-11-01&to=2026-11-30")
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString(".xlsx")))
                .andReturn().getResponse().getContentAsByteArray();
        var parts = unzip(body);
        String list = parts.get("xl/worksheets/sheet1.xml");
        String summary = parts.get("xl/worksheets/sheet2.xml");

        assertThat(list).contains("Novembro de 2026 · 5 movimentações · gerado em");
        // Texto continua texto, sem virar fórmula nem quebrar o XML.
        assertThat(list).contains(">=1+1 &lt;b&gt; &amp; fim</t>").contains(">linha 1 linha 2</t>");
        assertThat(list).contains("<v>46329</v>"); // 03/11/2026 como data de verdade
        assertThat(list).contains("<v>-1234.50</v>").contains("Conta de destino").contains("Fora dos totais");
        assertThat(list).doesNotContain("De quem").doesNotContain("Recorrente");
        // Receitas, despesas e resultado sem a transferência nem o dinheiro próprio.
        assertThat(list).contains("</f><v>3500.00</v>").contains("</f><v>2000.00</v>").contains("</f><v>1500.00</v>");
        assertThat(list).contains("<autoFilter ref=\"A7:H12\"/>");
        assertThat(summary).contains("</f><v>1234.50</v>").contains("</f><v>765.50</v>").doesNotContain("1665.50");
    }

    @Test
    void emptySpreadsheetIsStillValid() throws Exception {
        byte[] body = getJson(registerUser(), "/api/transactions/export/xlsx").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(unzip(body).get("xl/worksheets/sheet1.xml")).contains("Nenhuma movimentação neste período.")
                .doesNotContain("autoFilter");
    }

    /** Descompacta e confere que cada parte é um XML bem formado. */
    private static java.util.Map<String, String> unzip(byte[] file) throws Exception {
        java.util.Map<String, String> parts = new java.util.HashMap<>();
        try (var zip = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(file))) {
            for (var e = zip.getNextEntry(); e != null; e = zip.getNextEntry()) {
                byte[] content = zip.readAllBytes();
                javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
                        .parse(new java.io.ByteArrayInputStream(content));
                parts.put(e.getName(), new String(content, StandardCharsets.UTF_8));
            }
        }
        return parts;
    }
}
