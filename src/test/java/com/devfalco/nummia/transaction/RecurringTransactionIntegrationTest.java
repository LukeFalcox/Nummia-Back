package com.devfalco.nummia.transaction;

import com.devfalco.nummia.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RecurringTransactionIntegrationTest extends IntegrationTest {

    @Autowired
    RecurringTransactionScheduler scheduler;

    private String createRecurring(String token, String account, String category, LocalDate date, String description)
            throws Exception {
        String body = postJson(token, "/api/transactions", """
                {"type":"EXPENSE","amount":1200,"description":"%s","date":"%s","accountId":"%s",
                 "categoryId":"%s","recurring":true}""".formatted(description, date, account, category))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nextOccurrence").value(Recurrence.next(date, date.getDayOfMonth()).toString()))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private List<String> datesOf(String token, String account, String description) throws Exception {
        String body = getJson(token, "/api/transactions?size=100&accountId=" + account + "&search=" + description)
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.content[*].date");
    }

    @Test
    void generatesMissedMonthsOnceAndStopsWhenUnchecked() throws Exception {
        String token = registerUser();
        String account = createAccount(token, "Conta", "5000");
        String housing = categoryId(token, "EXPENSE", "Moradia");
        LocalDate today = LocalDate.now();
        LocalDate first = today.minusMonths(2);
        createRecurring(token, account, housing, first, "Aluguel");

        scheduler.run();
        scheduler.run(); // idempotente

        LocalDate second = Recurrence.next(first, first.getDayOfMonth());
        LocalDate third = Recurrence.next(second, first.getDayOfMonth());
        assertThat(datesOf(token, account, "Aluguel"))
                .containsExactly(third.toString(), second.toString(), first.toString());

        // só a mais recente guarda o próximo lançamento
        String body = getJson(token, "/api/transactions?search=Aluguel&accountId=" + account)
                .andReturn().getResponse().getContentAsString();
        List<Object> next = JsonPath.read(body, "$.content[?(@.nextOccurrence)].id");
        assertThat(next).hasSize(1);
        String headId = JsonPath.read(body, "$.content[0].id");
        assertThat(JsonPath.<String>read(body, "$.content[0].nextOccurrence"))
                .isEqualTo(Recurrence.next(third, first.getDayOfMonth()).toString());

        getJson(token, "/api/notifications")
                .andExpect(jsonPath("$.content[?(@.type == 'RECURRING_CREATED')]").isNotEmpty());

        // desmarcar "recorrente" encerra a série
        putJson(token, "/api/transactions/" + headId, """
                {"type":"EXPENSE","amount":1200,"description":"Aluguel","date":"%s","accountId":"%s",
                 "categoryId":"%s","recurring":false}""".formatted(third, account, housing))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextOccurrence").doesNotExist());
        getJson(token, "/api/transactions/" + headId).andExpect(jsonPath("$.recurring").value(false));
    }

    @Test
    void futureSeriesWaitsAndNonRecurringIsIgnored() throws Exception {
        String token = registerUser();
        String account = createAccount(token, "Conta", "0");
        String category = categoryId(token, "EXPENSE", "Assinaturas");
        createRecurring(token, account, category, LocalDate.now(), "Streaming");
        createTransaction(token, "EXPENSE", "10", LocalDate.now().minusMonths(3).toString(), account, category);

        scheduler.run();

        assertThat(datesOf(token, account, "Streaming")).hasSize(1);
        assertThat(datesOf(token, account, "Teste")).hasSize(1);
    }

    @Test
    void nextOccurrenceKeepsTheOriginalDay() {
        LocalDate jan31 = LocalDate.of(2027, 1, 31);
        LocalDate feb = Recurrence.next(jan31, 31);
        assertThat(feb).isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(Recurrence.next(feb, 31)).isEqualTo(LocalDate.of(2027, 3, 31));
    }

    @Test
    void chargeAlreadyInTheAccountBecomesTheMonthOfTheSeries() throws Exception {
        String token = registerUser();
        String account = createAccount(token, "Conta", "5000");
        String housing = categoryId(token, "EXPENSE", "Moradia");
        LocalDate first = LocalDate.now().minusMonths(1);
        createRecurring(token, account, housing, first, "Aluguel");
        LocalDate due = Recurrence.next(first, first.getDayOfMonth());
        // o banco cobrou três dias antes do dia previsto
        postJson(token, "/api/transactions", """
                {"type":"EXPENSE","amount":1200,"description":"Boleto aluguel centro","date":"%s","accountId":"%s","categoryId":"%s"}"""
                .formatted(due.minusDays(3), account, housing)).andExpect(status().isCreated());

        scheduler.run();

        getJson(token, "/api/transactions?accountId=" + account)
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].description").value("Boleto aluguel centro"))
                .andExpect(jsonPath("$.content[0].recurring").value(true))
                .andExpect(jsonPath("$.content[0].nextOccurrence")
                        .value(Recurrence.next(due, first.getDayOfMonth()).toString()));
    }
}
