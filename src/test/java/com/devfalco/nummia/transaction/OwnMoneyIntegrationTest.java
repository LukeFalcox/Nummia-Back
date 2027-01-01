package com.devfalco.nummia.transaction;

import com.devfalco.nummia.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** O usuário dos testes se chama "Teste". */
class OwnMoneyIntegrationTest extends IntegrationTest {

    private static final String TO_BROKER = "Transferência enviada pelo Pix - TESTE DA SILVA - XP INVESTIMENTOS CCTVM";

    private String create(String token, String type, String amount, String description, String account, String category)
            throws Exception {
        String body = postJson(token, "/api/transactions", """
                {"type":"%s","amount":%s,"description":"%s","date":"2026-12-10","accountId":"%s","categoryId":"%s"}"""
                .formatted(type, amount, description, account, category))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    @Test
    void oldTransactionsAreOnlySuggestedAndLeaveTheTotalsAfterConfirmation() throws Exception {
        String token = registerUser();
        String account = createAccount(token, "Banco", "5000");
        String other = categoryId(token, "EXPENSE", "Outras despesas");
        String income = categoryId(token, "INCOME", "Salário");
        String applied = create(token, "EXPENSE", "2000", "Aplicação RDB", account, other);
        String redeemed = create(token, "INCOME", "700", "Resgate RDB", account, income);
        String broker = create(token, "EXPENSE", "1000", TO_BROKER, account, other);
        create(token, "EXPENSE", "300", "Mercado", account, other);
        create(token, "INCOME", "4000", "Salário", account, income);
        postJson(token, "/api/budgets", """
                {"categoryId":"%s","month":"2026-12","limitAmount":500}""".formatted(other)).andExpect(status().isCreated());

        getJson(token, "/api/transactions/own-money/suggestions").andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", containsInAnyOrder(applied, redeemed, broker)));
        // só sugerir não muda nada
        getJson(token, "/api/analysis/summary?month=2026-12").andExpect(jsonPath("$.expense").value(3300))
                .andExpect(jsonPath("$.income").value(4700));

        // outra pessoa não mexe nos lançamentos
        String ids = "{\"ids\":[\"%s\",\"%s\",\"%s\"],\"ownMoney\":true}".formatted(applied, redeemed, broker);
        postJson(registerUser(), "/api/transactions/own-money", ids).andExpect(jsonPath("$.updated").value(0));
        postJson(token, "/api/transactions/own-money", ids).andExpect(status().isOk())
                .andExpect(jsonPath("$.updated").value(3));

        getJson(token, "/api/analysis/summary?month=2026-12")
                .andExpect(jsonPath("$.expense").value(300))
                .andExpect(jsonPath("$.income").value(4000))
                .andExpect(jsonPath("$.ownMoneyOut").value(3000))
                .andExpect(jsonPath("$.ownMoneyIn").value(700))
                .andExpect(jsonPath("$.expensesByCategory[0].total").value(300));
        getJson(token, "/api/analysis/comparison?month=2026-12").andExpect(jsonPath("$.currentExpense").value(300));
        getJson(token, "/api/budgets?month=2026-12").andExpect(jsonPath("$[0].spent").value(300));
        // o saldo da conta continua igual ao do banco
        getJson(token, "/api/accounts/" + account).andExpect(jsonPath("$.currentBalance").value(6400));
        getJson(token, "/api/transactions/own-money/suggestions").andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void refusedSuggestionsCountNormallyAndDoNotComeBack() throws Exception {
        String token = registerUser();
        String account = createAccount(token, "Banco", "0");
        String other = categoryId(token, "EXPENSE", "Outras despesas");
        String id = create(token, "EXPENSE", "1000", TO_BROKER, account, other);
        postJson(token, "/api/transactions/own-money", "{\"ids\":[\"%s\"],\"ownMoney\":false}".formatted(id))
                .andExpect(jsonPath("$.updated").value(1));
        getJson(token, "/api/transactions/own-money/suggestions").andExpect(jsonPath("$.length()").value(0));
        getJson(token, "/api/analysis/summary?month=2026-12").andExpect(jsonPath("$.expense").value(1000));

        // dá para mudar de ideia ao editar; editar sem o campo mantém a escolha
        String body = "{\"type\":\"EXPENSE\",\"amount\":1000,\"description\":\"XP\",\"date\":\"2026-12-10\",\"accountId\":\"%s\",\"categoryId\":\"%s\"%s}";
        putJson(token, "/api/transactions/" + id, body.formatted(account, other, ",\"ownMoney\":true"))
                .andExpect(jsonPath("$.ownMoney").value(true));
        putJson(token, "/api/transactions/" + id, body.formatted(account, other, ""))
                .andExpect(jsonPath("$.ownMoney").value(true));
        getJson(token, "/api/analysis/summary?month=2026-12").andExpect(jsonPath("$.expense").value(0));
    }

    @Test
    void importMarksOwnMoney() throws Exception {
        String token = registerUser();
        String account = createAccount(token, "Nubank", "0");
        String other = categoryId(token, "EXPENSE", "Outras despesas");
        String csv = "Data,Valor,Identificador,Descrição\n03/12/2026,-50.00,a,Mercado\n02/12/2026,-1000.00,b,"
                + TO_BROKER + "\n01/12/2026,-2000.00,c,Aplicação RDB\n";
        mvc.perform(multipart("/api/transactions/import/preview")
                        .file(new MockMultipartFile("file", "e.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8)))
                        .param("accountId", account).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].ownMoney").value(false))
                .andExpect(jsonPath("$.items[1].ownMoney").value(true))
                .andExpect(jsonPath("$.items[2].ownMoney").value(true));

        // a aplicação sem o campo é a tela antiga, ainda aberta no navegador de alguém
        postJson(token, "/api/transactions/import", """
                {"accountId":"%1$s","items":[
                  {"date":"2026-12-03","description":"Mercado","amount":50,"type":"EXPENSE","categoryId":"%2$s"},
                  {"date":"2026-12-02","description":"XP","amount":1000,"type":"EXPENSE","categoryId":"%2$s","ownMoney":true},
                  {"date":"2026-12-01","description":"Aplicação RDB","amount":2000,"type":"EXPENSE","categoryId":"%2$s","investmentName":"RDB Nubank"}
                ]}""".formatted(account, other)).andExpect(status().isCreated());
        getJson(token, "/api/analysis/summary?month=2026-12")
                .andExpect(jsonPath("$.expense").value(50))
                .andExpect(jsonPath("$.ownMoneyOut").value(3000));
        getJson(token, "/api/accounts/" + account).andExpect(jsonPath("$.currentBalance").value(-3050));
    }

    @Test
    void investmentIncomeStaysOutOfTheTotalsUnlessThePersonSaysOtherwise() throws Exception {
        String token = registerUser();
        String bank = createAccount(token, "Banco", "0");
        String broker = JsonPath.read(postJson(token, "/api/accounts", """
                {"name":"XP","type":"INVESTMENT","initialBalance":0}""").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        String salary = categoryId(token, "INCOME", "Salário");
        String investments = categoryId(token, "INCOME", "Investimentos");
        String otherIncome = categoryId(token, "INCOME", "Outras receitas");
        String otherExpense = categoryId(token, "EXPENSE", "Outras despesas");
        create(token, "INCOME", "4000", "Salário", bank, salary);
        create(token, "INCOME", "100", "Reembolso", bank, otherIncome);
        String yield = create(token, "INCOME", "30", "Rendimento", bank, investments);
        create(token, "INCOME", "12", "JUROS S/ CAPITAL DE CLIENTES ABCD4", broker, otherIncome);
        create(token, "EXPENSE", "5", "Taxa da corretora", broker, otherExpense);

        getJson(token, "/api/analysis/summary?month=2026-12")
                .andExpect(jsonPath("$.income").value(4100))
                .andExpect(jsonPath("$.expense").value(0))
                .andExpect(jsonPath("$.ownMoneyIn").value(42))
                .andExpect(jsonPath("$.ownMoneyOut").value(5))
                .andExpect(jsonPath("$.incomesByCategory[*].name", containsInAnyOrder("Salário", "Outras receitas")));
        getJson(token, "/api/transactions/" + yield).andExpect(jsonPath("$.ownMoney").value(true));
        // o dinheiro continua no saldo da conta
        getJson(token, "/api/accounts/" + bank).andExpect(jsonPath("$.currentBalance").value(4130));

        // quem quiser contar, conta
        putJson(token, "/api/transactions/" + yield, """
                {"type":"INCOME","amount":30,"description":"Rendimento","date":"2026-12-10","accountId":"%s",
                 "categoryId":"%s","ownMoney":false}""".formatted(bank, investments))
                .andExpect(jsonPath("$.ownMoney").value(false));
        getJson(token, "/api/analysis/summary?month=2026-12").andExpect(jsonPath("$.income").value(4130));
    }

    @Test
    void dailyViewHasNothingFromInvestments() throws Exception {
        String token = registerUser();
        String bank = createAccount(token, "Banco", "1000");
        String wallet = createAccount(token, "Carteira", "0");
        String broker = JsonPath.read(postJson(token, "/api/accounts", """
                {"name":"XP","type":"INVESTMENT","initialBalance":700}""").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        String salary = categoryId(token, "INCOME", "Salário");
        String investments = categoryId(token, "INCOME", "Investimentos");
        String other = categoryId(token, "EXPENSE", "Outras despesas");
        create(token, "EXPENSE", "50", "Mercado", bank, other);
        create(token, "INCOME", "300", "Salário", bank, salary);
        create(token, "INCOME", "30", "Rendimento", bank, investments);
        create(token, "EXPENSE", "5", "Taxa da corretora", broker, other);
        String applied = create(token, "EXPENSE", "100", "Aplicação RDB", bank, other);
        postJson(token, "/api/transactions/own-money", "{\"ids\":[\"%s\"],\"ownMoney\":true}".formatted(applied))
                .andExpect(status().isOk());
        for (String[] t : new String[][]{{"Saque", bank, wallet}, {"Para a XP", bank, broker}, {"Da XP", broker, bank}}) {
            postJson(token, "/api/transactions", """
                    {"type":"TRANSFER","amount":10,"description":"%s","date":"2026-12-10","accountId":"%s","destinationAccountId":"%s"}"""
                    .formatted((Object[]) t)).andExpect(status().isCreated());
        }

        getJson(token, "/api/transactions?daily=true").andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].description", containsInAnyOrder("Mercado", "Salário", "Saque")))
                .andExpect(jsonPath("$.totalElements").value(3));
        getJson(token, "/api/transactions").andExpect(jsonPath("$.totalElements").value(8));
        getJson(token, "/api/dashboard?month=2026-12")
                .andExpect(jsonPath("$.recentTransactions[*].description", containsInAnyOrder("Mercado", "Salário", "Saque")))
                .andExpect(jsonPath("$.summary.income").value(300))
                .andExpect(jsonPath("$.summary.expense").value(50))
                // 1000 - 50 + 300 + 30 - 100, sem a corretora; a ida e a volta da XP se anulam
                .andExpect(jsonPath("$.summary.totalBalance").value(1180));
    }
}
