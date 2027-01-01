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

    private String createCard(String token, String name) throws Exception {
        String body = postJson(token, "/api/accounts", """
                {"name":"%s","type":"CREDIT_CARD","creditLimit":5000}""".formatted(name))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    @Test
    void cardInvoicePaymentBecomesTransferAndIsNotCountedTwice() throws Exception {
        String token = registerUser();
        String bank = createAccount(token, "Banco", "1000");
        String card = createCard(token, "Cartão");

        // extrato do banco: a fatura vira transferência para o cartão; conta de consumo e compra, não
        preview(token, bank, """
                Data,Valor,Identificador,Descrição
                10/12/2026,-300.00,a,Pagamento de fatura
                11/12/2026,-90.00,b,Pagamento fatura Vivo
                12/12/2026,-20.00,c,Pagamento com cartão de débito padaria
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].transfer").value(false))
                .andExpect(jsonPath("$.items[1].transfer").value(false))
                .andExpect(jsonPath("$.items[2].transfer").value(true))
                .andExpect(jsonPath("$.items[2].transferAccountId").value(card));

        // no cartão, o mesmo pagamento (que caiu 2 dias depois) já consta como lançado
        String invoice = """
                date,title,amount
                2026-12-05,Ifood,45.90
                2026-12-12,Pagamento recebido,-300.00
                """;
        preview(token, card, invoice)
                .andExpect(jsonPath("$.items[0].transfer").value(true))
                .andExpect(jsonPath("$.items[0].transferAccountId").value(bank))
                .andExpect(jsonPath("$.items[0].duplicate").value(false))
                .andExpect(jsonPath("$.items[1].transfer").value(false));
        postJson(token, "/api/transactions", """
                {"type":"TRANSFER","amount":300,"description":"Fatura","date":"2026-12-10","accountId":"%s",
                 "destinationAccountId":"%s"}""".formatted(bank, card)).andExpect(status().isCreated());
        preview(token, card, invoice).andExpect(jsonPath("$.items[0].duplicate").value(true));
        // reimportar o extrato do banco também reconhece
        preview(token, bank, "Data,Valor,Identificador,Descrição\n10/12/2026,-300.00,a,Pagamento de fatura\n")
                .andExpect(jsonPath("$.items[0].duplicate").value(true));
    }

    @Test
    void importsTransfersInBothDirectionsWithoutIncomeOrExpense() throws Exception {
        String token = registerUser();
        String bank = createAccount(token, "Banco", "1000");
        String card = createCard(token, "Cartão");
        postJson(token, "/api/transactions/import", """
                {"accountId":"%s","items":[
                  {"date":"2026-12-10","description":"Pagamento recebido","amount":300,"type":"INCOME","transferAccountId":"%s"},
                  {"date":"2026-12-11","description":"Devolução","amount":50,"type":"EXPENSE","transferAccountId":"%s"}
                ]}""".formatted(card, bank, bank))
                .andExpect(status().isCreated());
        getJson(token, "/api/accounts/" + bank).andExpect(jsonPath("$.currentBalance").value(750.00));
        getJson(token, "/api/accounts/" + card).andExpect(jsonPath("$.currentBalance").value(250.00));
        getJson(token, "/api/analysis/summary?month=2026-12")
                .andExpect(jsonPath("$.income").value(0.00)).andExpect(jsonPath("$.expense").value(0.00));
    }

    @Test
    void cannotImportTransferToSomeoneElsesAccount() throws Exception {
        String token = registerUser();
        String bank = createAccount(token, "Banco", "0");
        String foreign = createAccount(registerUser(), "Alheia", "0");
        postJson(token, "/api/transactions/import", """
                {"accountId":"%s","items":[
                  {"date":"2026-12-10","description":"X","amount":10,"type":"EXPENSE","transferAccountId":"%s"}
                ]}""".formatted(bank, foreign)).andExpect(status().isNotFound());
    }

    @Test
    void paymentWithoutAnyCardStaysAnExpense() throws Exception {
        String token = registerUser();
        String bank = createAccount(token, "Banco", "0");
        preview(token, bank, "Data,Valor,Identificador,Descrição\n10/12/2026,-300.00,a,Pagamento de fatura\n")
                .andExpect(jsonPath("$.items[0].transfer").value(false));
    }

    @Test
    void applicationsAndWithdrawalsUpdateTheInvestmentsTab() throws Exception {
        String token = registerUser();
        String account = createAccount(token, "Nubank", "5000");
        preview(token, account, """
                Data,Valor,Identificador,Descrição
                01/12/2026,-1000.00,a,Aplicação RDB
                10/12/2026,-500.00,b,Aplicação RDB
                15/12/2026,200.00,c,Resgate RDB
                16/12/2026,-30.00,d,Uber *Trip
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].investmentName").doesNotExist())
                .andExpect(jsonPath("$.items[1].investmentName").value("RDB Nubank"))
                .andExpect(jsonPath("$.items[3].investmentName").value("RDB Nubank"));

        String other = categoryId(token, "EXPENSE", "Outras despesas");
        String otherIncome = categoryId(token, "INCOME", "Investimentos");
        postJson(token, "/api/transactions/import", """
                {"accountId":"%1$s","items":[
                  {"date":"2026-12-01","description":"Aplicação RDB","amount":1000,"type":"EXPENSE","categoryId":"%2$s","investmentName":"RDB Nubank"},
                  {"date":"2026-12-10","description":"Aplicação RDB","amount":500,"type":"EXPENSE","categoryId":"%2$s","investmentName":"RDB Nubank"},
                  {"date":"2026-12-15","description":"Resgate RDB","amount":200,"type":"INCOME","categoryId":"%3$s","investmentName":"RDB Nubank"}
                ]}""".formatted(account, other, otherIncome))
                .andExpect(status().isCreated());

        getJson(token, "/api/investments")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("RDB Nubank"))
                .andExpect(jsonPath("$[0].source").value("MANUAL"))
                .andExpect(jsonPath("$[0].subtype").value("RDB"))
                .andExpect(jsonPath("$[0].institution").value("Nubank"))
                .andExpect(jsonPath("$[0].balance").value(1300))
                .andExpect(jsonPath("$[0].investedAmount").value(1300));
    }

    @Test
    void alreadyImportedApplicationsCanUpdateOnlyTheInvestment() throws Exception {
        String token = registerUser();
        String account = createAccount(token, "Nubank", "5000");
        String other = categoryId(token, "EXPENSE", "Outras despesas");
        // importada antes da correção: virou só um débito na conta
        createTransaction(token, "EXPENSE", "1000.00", "2026-12-01", account, other);

        preview(token, account, """
                Data,Valor,Identificador,Descrição
                01/12/2026,-1000.00,a,Aplicação RDB
                """)
                .andExpect(jsonPath("$.items[0].duplicate").value(true))
                .andExpect(jsonPath("$.items[0].investmentName").value("RDB Nubank"));

        postJson(token, "/api/transactions/import", """
                {"accountId":"%s","items":[
                  {"date":"2026-12-01","description":"Aplicação RDB","amount":1000,"type":"EXPENSE",
                   "investmentName":"RDB Nubank","investmentOnly":true}
                ]}""".formatted(account))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.imported").value(0))
                .andExpect(jsonPath("$.investmentsUpdated").value(1));

        getJson(token, "/api/investments").andExpect(jsonPath("$[0].balance").value(1000));
        // o débito não dobra e a cota de importações do Grátis não é gasta
        getJson(token, "/api/accounts/" + account).andExpect(jsonPath("$.currentBalance").value(4000));
        getJson(token, "/api/billing/plan").andExpect(jsonPath("$.usage.imports.used").value(0));
    }

    @Test
    void recurringAndPaidBillsAreRecognizedOnNearbyDays() throws Exception {
        String token = registerUser();
        String account = createAccount(token, "Nubank", "9000");
        String housing = categoryId(token, "EXPENSE", "Moradia");
        String tx = """
                {"type":"EXPENSE","amount":%s,"description":"%s","date":"%s","accountId":"%s","categoryId":"%s","recurring":%s}""";
        postJson(token, "/api/transactions", tx.formatted("99.90", "Academia Forma", "2026-12-10", account, housing, true))
                .andExpect(status().isCreated());
        postJson(token, "/api/transactions", tx.formatted("7.50", "Café da Praça", "2026-12-10", account, housing, false))
                .andExpect(status().isCreated());
        String bill = JsonPath.read(postJson(token, "/api/bills", """
                {"type":"EXPENSE","description":"Aluguel","amount":1500,"dueDate":"2026-12-10","categoryId":"%s"}"""
                .formatted(housing)).andReturn().getResponse().getContentAsString(), "$.id");
        postJson(token, "/api/bills/" + bill + "/pay", """
                {"accountId":"%s","date":"2026-12-10"}""".formatted(account)).andExpect(status().isOk());

        preview(token, account, """
                Data,Valor,Identificador,Descrição
                15/12/2026,-99.90,a,Compra no débito - ACADEMIA FORMA LTDA
                12/12/2026,-1500.00,b,Pix enviado - Fulano de Tal
                11/12/2026,-7.50,c,Café da Praça
                10/12/2026,-3.00,d,Outra coisa
                """)
                // recorrente, cinco dias depois
                .andExpect(jsonPath("$.items[0].duplicate").value(true))
                .andExpect(jsonPath("$.items[0].existing.date").value("2026-12-10"))
                // conta paga com outro nome no banco: só avisa
                .andExpect(jsonPath("$.items[1].duplicate").value(false))
                .andExpect(jsonPath("$.items[1].existing.description").value("Aluguel"))
                // gasto comum repetido no dia seguinte é outro gasto
                .andExpect(jsonPath("$.items[2].duplicate").value(false))
                .andExpect(jsonPath("$.items[2].existing").doesNotExist())
                .andExpect(jsonPath("$.items[3].duplicate").value(false));
    }
}
