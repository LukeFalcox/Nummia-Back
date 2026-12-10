package com.devfalco.nummia.transaction.importer;

import com.devfalco.nummia.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties = "nummia.billing.free-max-imports=1")
class StatementImportIntegrationTest extends IntegrationTest {

    private static final String CSV = """
            Data,Valor,Identificador,Descrição
            03/12/2026,-32.50,a,Uber *Trip
            04/12/2026,-80.00,b,Farmácia Popular
            05/12/2026,3500.00,c,Salário Empresa X
            """;

    private ResultActions preview(String token, String accountId, String content) throws Exception {
        var file = new MockMultipartFile("file", "extrato.csv", "text/csv", content.getBytes(StandardCharsets.UTF_8));
        return mvc.perform(multipart("/api/transactions/import/preview").file(file).param("accountId", accountId)
                .header("Authorization", "Bearer " + token));
    }

    @Test
    void previewSuggestsCategoriesFlagsDuplicatesAndImports() throws Exception {
        String token = registerUser();
        String account = createAccount(token, "Nubank", "0");
        String health = categoryId(token, "EXPENSE", "Saúde");
        // já lançada à mão: mesma data, tipo e valor
        createTransaction(token, "EXPENSE", "80.00", "2026-12-04", account, health);

        String body = preview(token, account, CSV)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.format").value("CSV"))
                .andExpect(jsonPath("$.items.length()").value(3))
                // ordenado da data mais recente para a mais antiga
                .andExpect(jsonPath("$.items[0].type").value("INCOME"))
                .andExpect(jsonPath("$.items[0].amount").value(3500.00))
                .andExpect(jsonPath("$.items[0].categoryId").value(categoryId(token, "INCOME", "Salário")))
                .andExpect(jsonPath("$.items[1].duplicate").value(true))
                .andExpect(jsonPath("$.items[2].description").value("Uber *Trip"))
                .andExpect(jsonPath("$.items[2].type").value("EXPENSE"))
                .andExpect(jsonPath("$.items[2].amount").value(32.50))
                .andExpect(jsonPath("$.items[2].categoryId").value(categoryId(token, "EXPENSE", "Transporte")))
                .andExpect(jsonPath("$.items[2].duplicate").value(false))
                .andReturn().getResponse().getContentAsString();

        String salary = JsonPath.read(body, "$.items[0].categoryId");
        String transport = JsonPath.read(body, "$.items[2].categoryId");
        postJson(token, "/api/transactions/import", """
                {"accountId":"%s","items":[
                  {"date":"2026-12-05","description":"Salário Empresa X","amount":3500.00,"type":"INCOME","categoryId":"%s"},
                  {"date":"2026-12-03","description":"Uber *Trip","amount":32.50,"type":"EXPENSE","categoryId":"%s"}
                ]}""".formatted(account, salary, transport))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.imported").value(2));

        getJson(token, "/api/transactions?accountId=" + account)
                .andExpect(jsonPath("$.totalElements").value(3));
        getJson(token, "/api/accounts/" + account)
                .andExpect(jsonPath("$.currentBalance").value(3500.00 - 32.50 - 80.00));
        getJson(token, "/api/billing/plan")
                .andExpect(jsonPath("$.usage.imports.used").value(1))
                .andExpect(jsonPath("$.usage.imports.max").value(1));

        // o mesmo extrato de novo: agora a categoria vem do histórico e a cota do Grátis acabou
        preview(token, account, CSV)
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.limit").value("IMPORTS"));
    }

    @Test
    void rejectsInvalidFilesAndOtherUsersAccounts() throws Exception {
        String token = registerUser();
        String account = createAccount(token, "Conta", "0");
        preview(token, account, "nome,idade\nAna,30\n")
                .andExpect(status().isUnprocessableContent());

        String other = registerUser();
        preview(other, account, CSV).andExpect(status().isNotFound());
    }

    @Test
    void importRejectsTransfersAndWrongCategoryType() throws Exception {
        String token = registerUser();
        String account = createAccount(token, "Conta", "0");
        String income = categoryId(token, "INCOME", "Salário");
        postJson(token, "/api/transactions/import", """
                {"accountId":"%s","items":[
                  {"date":"2026-12-05","description":"X","amount":10,"type":"EXPENSE","categoryId":"%s"}
                ]}""".formatted(account, income))
                .andExpect(status().isUnprocessableContent());
        getJson(token, "/api/transactions?accountId=" + account)
                .andExpect(jsonPath("$.totalElements").value(0));
    }
}
