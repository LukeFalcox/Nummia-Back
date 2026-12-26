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
}
