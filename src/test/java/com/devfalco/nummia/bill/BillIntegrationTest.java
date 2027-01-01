package com.devfalco.nummia.bill;

import com.devfalco.nummia.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.YearMonth;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BillIntegrationTest extends IntegrationTest {

    private String createBill(String token, String type, String category, String description, String amount,
                              LocalDate due, boolean monthly) throws Exception {
        String body = postJson(token, "/api/bills", """
                {"type":"%s","description":"%s","amount":%s,"dueDate":"%s","categoryId":"%s","monthly":%s}"""
                .formatted(type, description, amount, due, category, monthly))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    @Test
    void payingCreatesTheTransactionAndTheNextMonthlyBill() throws Exception {
        String token = registerUser();
        String account = createAccount(token, "Conta", "1000");
        String housing = categoryId(token, "EXPENSE", "Moradia");
        String salary = categoryId(token, "INCOME", "Salário");
        LocalDate today = LocalDate.now();
        // Vence hoje: um dia fixo do mês ficaria vencido nos dias 29, 30 e 31.
        LocalDate due = today;

        String rent = createBill(token, "EXPENSE", housing, "Aluguel", "1500", due, true);
        createBill(token, "INCOME", salary, "Freela", "800", YearMonth.now().atEndOfMonth(), false);
        createBill(token, "EXPENSE", housing, "Condomínio", "300", today.minusMonths(1), false);

        // mês atual + a vencida do mês passado
        getJson(token, "/api/bills")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bills.length()").value(3))
                .andExpect(jsonPath("$.bills[0].description").value("Condomínio"))
                .andExpect(jsonPath("$.bills[0].status").value("OVERDUE"))
                .andExpect(jsonPath("$.summary.toPay").value(1800))
                .andExpect(jsonPath("$.summary.toReceive").value(800))
                .andExpect(jsonPath("$.summary.overdue").value(300))
                .andExpect(jsonPath("$.summary.overdueCount").value(1));

        postJson(token, "/api/bills/" + rent + "/pay", """
                {"accountId":"%s","date":"%s"}""".formatted(account, today))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.account.name").value("Conta"))
                .andExpect(jsonPath("$.transactionId").isNotEmpty());
        getJson(token, "/api/accounts/" + account).andExpect(jsonPath("$.currentBalance").value(-500));

        // a do próximo mês foi criada
        String next = YearMonth.now().plusMonths(1).toString();
        getJson(token, "/api/bills?includeOverdue=false&month=" + next)
                .andExpect(jsonPath("$.bills.length()").value(1))
                .andExpect(jsonPath("$.bills[0].description").value("Aluguel"))
                .andExpect(jsonPath("$.bills[0].dueDate").value(due.plusMonths(1).toString()))
                .andExpect(jsonPath("$.bills[0].status").value("PENDING"));

        // pagar de novo é erro; editar paga também
        postJson(token, "/api/bills/" + rent + "/pay", """
                {"accountId":"%s"}""".formatted(account)).andExpect(status().isUnprocessableEntity());

        // desfazer devolve o saldo e não duplica a do próximo mês ao pagar outra vez
        postJson(token, "/api/bills/" + rent + "/unpay", "{}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").isNotEmpty());
        getJson(token, "/api/accounts/" + account).andExpect(jsonPath("$.currentBalance").value(1000));
        postJson(token, "/api/bills/" + rent + "/pay", """
                {"accountId":"%s","amount":1450}""".formatted(account)).andExpect(status().isOk());
        getJson(token, "/api/accounts/" + account).andExpect(jsonPath("$.currentBalance").value(-450));
        getJson(token, "/api/bills?includeOverdue=false&month=" + next)
                .andExpect(jsonPath("$.bills.length()").value(1));
    }

    @Test
    void validatesCategoryTypeAndOwnership() throws Exception {
        String token = registerUser();
        String salary = categoryId(token, "INCOME", "Salário");
        postJson(token, "/api/bills", """
                {"type":"EXPENSE","description":"Luz","amount":100,"dueDate":"%s","categoryId":"%s"}"""
                .formatted(LocalDate.now(), salary)).andExpect(status().isUnprocessableEntity());

        String housing = categoryId(token, "EXPENSE", "Moradia");
        String id = createBill(token, "EXPENSE", housing, "Luz", "100", LocalDate.now(), false);
        String other = registerUser();
        getJson(other, "/api/bills/" + id).andExpect(status().isNotFound());
        deleteReq(token, "/api/bills/" + id).andExpect(status().isNoContent());
    }

    private double expenseOfTheMonth(String token) throws Exception {
        String body = getJson(token, "/api/analysis/summary").andReturn().getResponse().getContentAsString();
        return JsonPath.<Number>read(body, "$.expense").doubleValue();
    }

    @Test
    void payingWithATransactionFromTheStatementDoesNotCountTwice() throws Exception {
        String token = registerUser();
        String account = createAccount(token, "Conta", "5000");
        String housing = categoryId(token, "EXPENSE", "Moradia");
        LocalDate today = LocalDate.now();
        String imported = createTransaction(token, "EXPENSE", "1500", today.toString(), account, housing);
        createTransaction(token, "EXPENSE", "40", today.toString(), account, housing);
        createTransaction(token, "EXPENSE", "1500", today.minusDays(40).toString(), account, housing);
        String rent = createBill(token, "EXPENSE", housing, "Aluguel", "1500", today, true);

        getJson(token, "/api/bills/" + rent + "/matches")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(imported))
                .andExpect(jsonPath("$[0].likely").value(false))
                .andExpect(jsonPath("$[0].account.name").value("Conta"));

        String pay = """
                {"accountId":"%s","transactionId":"%s"}""".formatted(account, imported);
        postJson(token, "/api/bills/" + rent + "/pay", pay)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.transactionId").value(imported));
        org.assertj.core.api.Assertions.assertThat(expenseOfTheMonth(token)).isEqualTo(1540);

        // a mesma movimentação não paga outra conta
        String other = createBill(token, "EXPENSE", housing, "Garagem", "1500", today, false);
        getJson(token, "/api/bills/" + other + "/matches").andExpect(jsonPath("$.length()").value(0));
        postJson(token, "/api/bills/" + other + "/pay", pay).andExpect(status().isUnprocessableEntity());

        // desfazer solta a movimentação, mas não a apaga
        postJson(token, "/api/bills/" + rent + "/unpay", "{}").andExpect(jsonPath("$.transactionId").doesNotExist());
        getJson(token, "/api/transactions/" + imported).andExpect(status().isOk());
        getJson(token, "/api/bills/" + rent + "/matches").andExpect(jsonPath("$.length()").value(1));
        // paga do jeito antigo e desfaz: aí sim a movimentação criada some
        String created = JsonPath.read(postJson(token, "/api/bills/" + rent + "/pay", """
                {"accountId":"%s"}""".formatted(account)).andReturn().getResponse().getContentAsString(), "$.transactionId");
        postJson(token, "/api/bills/" + rent + "/unpay", "{}").andExpect(status().isOk());
        getJson(token, "/api/transactions/" + created).andExpect(status().isNotFound());
    }

    @Test
    void matchesRespectTypeAndOwner() throws Exception {
        String token = registerUser();
        String account = createAccount(token, "Conta", "0");
        LocalDate today = LocalDate.now();
        String income = createTransaction(token, "INCOME", "100", today.toString(), account,
                categoryId(token, "INCOME", "Salário"));
        String bill = createBill(token, "EXPENSE", categoryId(token, "EXPENSE", "Moradia"), "Luz", "100", today, false);
        getJson(token, "/api/bills/" + bill + "/matches").andExpect(jsonPath("$.length()").value(0));
        postJson(token, "/api/bills/" + bill + "/pay", """
                {"accountId":"%s","transactionId":"%s"}""".formatted(account, income))
                .andExpect(status().isUnprocessableEntity());
        // descrição parecida aceita valor diferente, mas só o mesmo valor é dado como certo
        for (String amount : new String[]{"112", "100"}) {
            postJson(token, "/api/transactions", """
                    {"type":"EXPENSE","amount":%s,"description":"Boleto luz","date":"%s","accountId":"%s","categoryId":"%s"}"""
                    .formatted(amount, today, account, categoryId(token, "EXPENSE", "Moradia")))
                    .andExpect(status().isCreated());
        }
        getJson(token, "/api/bills/" + bill + "/matches")
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].likely").value(true))
                .andExpect(jsonPath("$[1].amount").value(112))
                .andExpect(jsonPath("$[1].likely").value(false));
        String stranger = registerUser();
        getJson(stranger, "/api/bills/" + bill + "/matches").andExpect(status().isNotFound());
        String foreign = createTransaction(stranger, "EXPENSE", "100", today.toString(),
                createAccount(stranger, "Outra", "0"), categoryId(stranger, "EXPENSE", "Moradia"));
        postJson(token, "/api/bills/" + bill + "/pay", """
                {"accountId":"%s","transactionId":"%s"}""".formatted(account, foreign))
                .andExpect(status().isNotFound());
    }
}
