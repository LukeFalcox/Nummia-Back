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
}
