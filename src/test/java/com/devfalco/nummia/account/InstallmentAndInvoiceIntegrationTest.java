package com.devfalco.nummia.account;

import com.devfalco.nummia.account.invoice.InvoicePeriod;
import com.devfalco.nummia.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InstallmentAndInvoiceIntegrationTest extends IntegrationTest {

    @org.springframework.beans.factory.annotation.Autowired
    AccountRepository accounts;
    @org.springframework.beans.factory.annotation.Autowired
    com.devfalco.nummia.notification.NotificationScheduler scheduler;

    private String createCard(String token) throws Exception {
        String body = postJson(token, "/api/accounts", """
                {"name":"Cartão","type":"CREDIT_CARD","creditLimit":5000,"closingDay":3,"dueDay":10}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.closingDay").value(3))
                .andExpect(jsonPath("$.dueDay").value(10))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    @Test
    void invoicePeriodFollowsClosingAndDueDays() {
        // fecha dia 3, vence dia 10: a fatura de março vai de 03/02 a 02/03
        var march = InvoicePeriod.of(YearMonth.of(2027, 3), 3, 10);
        assertThat(march.start()).isEqualTo(LocalDate.of(2027, 2, 3));
        assertThat(march.end()).isEqualTo(LocalDate.of(2027, 3, 2));
        assertThat(march.dueDate()).isEqualTo(LocalDate.of(2027, 3, 10));
        // compra no dia do fechamento vai para a próxima
        assertThat(InvoicePeriod.containing(LocalDate.of(2027, 3, 3), 3, 10).month()).isEqualTo(YearMonth.of(2027, 4));
        // fecha dia 28, vence dia 5: o fechamento é no mês anterior; fevereiro encurta o dia
        var april = InvoicePeriod.of(YearMonth.of(2027, 4), 28, 5);
        assertThat(april.closingDate()).isEqualTo(LocalDate.of(2027, 3, 28));
        assertThat(april.start()).isEqualTo(LocalDate.of(2027, 2, 28));
        // sem fechamento: mês do calendário
        var plain = InvoicePeriod.of(YearMonth.of(2027, 2), null, null);
        assertThat(plain.start()).isEqualTo(LocalDate.of(2027, 2, 1));
        assertThat(plain.end()).isEqualTo(LocalDate.of(2027, 2, 28));
    }

    @Test
    void installmentPurchaseSpreadsOverInvoicesAndCanBeDeleted() throws Exception {
        String token = registerUser();
        String card = createCard(token);
        String shopping = categoryId(token, "EXPENSE", "Compras");
        LocalDate today = LocalDate.now();

        String body = postJson(token, "/api/transactions", """
                {"type":"EXPENSE","amount":1000,"description":"Geladeira","date":"%s","accountId":"%s",
                 "categoryId":"%s","installments":3}""".formatted(today, card, shopping))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.installmentNumber").value(1))
                .andExpect(jsonPath("$.installmentTotal").value(3))
                .andExpect(jsonPath("$.amount").value(333.34))
                .andExpect(jsonPath("$.description").value("Geladeira (1/3)"))
                .andReturn().getResponse().getContentAsString();
        String firstId = JsonPath.read(body, "$.id");

        String list = getJson(token, "/api/transactions?size=50&accountId=" + card)
                .andReturn().getResponse().getContentAsString();
        List<String> dates = JsonPath.read(list, "$.content[*].date");
        assertThat(dates).containsExactly(today.plusMonths(2).toString(), today.plusMonths(1).toString(), today.toString());
        List<Double> amounts = JsonPath.read(list, "$.content[*].amount");
        assertThat(amounts).containsExactly(333.33, 333.33, 333.34);

        // as parcelas futuras não mexem no saldo de hoje
        getJson(token, "/api/accounts/" + card).andExpect(jsonPath("$.currentBalance").value(-333.34));

        // três faturas seguidas, uma parcela em cada
        String upcoming = getJson(token, "/api/accounts/" + card + "/invoices?count=3")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("OPEN"))
                .andReturn().getResponse().getContentAsString();
        List<Double> totals = JsonPath.read(upcoming, "$[*].total");
        assertThat(totals).containsExactly(333.34, 333.33, 333.33);

        getJson(token, "/api/accounts/" + card + "/invoice")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transactions.length()").value(1))
                .andExpect(jsonPath("$.transactions[0].installmentNumber").value(1));

        // parcelas futuras não aparecem nas recentes do painel
        getJson(token, "/api/dashboard").andExpect(jsonPath("$.recentTransactions.length()").value(1));

        // excluir "esta e as próximas" a partir da 2ª deixa só a 1ª
        String secondId = JsonPath.read(list, "$.content[1].id");
        deleteReq(token, "/api/transactions/" + secondId + "?scope=FUTURE").andExpect(status().isNoContent());
        getJson(token, "/api/transactions?accountId=" + card).andExpect(jsonPath("$.totalElements").value(1));
        deleteReq(token, "/api/transactions/" + firstId + "?scope=ALL").andExpect(status().isNoContent());
        getJson(token, "/api/transactions?accountId=" + card).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void onlyExpensesCanBeSplitAndInvoicesOnlyForCards() throws Exception {
        String token = registerUser();
        String account = createAccount(token, "Conta", "100");
        String salary = categoryId(token, "INCOME", "Salário");
        postJson(token, "/api/transactions", """
                {"type":"INCOME","amount":300,"description":"Salário","date":"%s","accountId":"%s",
                 "categoryId":"%s","installments":3}""".formatted(LocalDate.now(), account, salary))
                .andExpect(status().isUnprocessableEntity());
        getJson(token, "/api/accounts/" + account + "/invoice").andExpect(status().isUnprocessableEntity());
    }

    private void transfer(String token, String from, String to, String amount, LocalDate date) throws Exception {
        postJson(token, "/api/transactions", """
                {"type":"TRANSFER","amount":%s,"description":"Pagamento","date":"%s","accountId":"%s",
                 "destinationAccountId":"%s"}""".formatted(amount, date, from, to)).andExpect(status().isCreated());
    }

    @Test
    void cardSeparatesClosedAndOpenInvoicesAndReservesInstallments() throws Exception {
        String token = registerUser();
        String bank = createAccount(token, "Banco", "5000");
        String card = createCard(token);
        String shopping = categoryId(token, "EXPENSE", "Compras");
        LocalDate today = LocalDate.now();
        var open = InvoicePeriod.containing(today, 3, 10);
        var closed = InvoicePeriod.of(open.month().minusMonths(1), 3, 10);

        createTransaction(token, "EXPENSE", "500", open.start().minusDays(1).toString(), card, shopping);
        createTransaction(token, "EXPENSE", "100", today.toString(), card, shopping);
        postJson(token, "/api/transactions", """
                {"type":"EXPENSE","amount":1200,"description":"TV","date":"%s","accountId":"%s",
                 "categoryId":"%s","installments":12}""".formatted(today, card, shopping))
                .andExpect(status().isCreated());

        getJson(token, "/api/accounts/" + card)
                .andExpect(jsonPath("$.card.closedInvoice").value(500.00))
                .andExpect(jsonPath("$.card.closedDueDate").value(closed.dueDate().toString()))
                .andExpect(jsonPath("$.card.openInvoice").value(200.00))
                // 500 + 100 + a compra inteira de 1.200
                .andExpect(jsonPath("$.card.committed").value(1800.00))
                .andExpect(jsonPath("$.card.availableLimit").value(3200.00));
        getJson(token, "/api/accounts/" + bank).andExpect(jsonPath("$.card").doesNotExist());

        // a fechada aparece antes da aberta quando pedida
        getJson(token, "/api/accounts/" + card + "/invoices?count=2&past=1")
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].status").value("CLOSED"))
                .andExpect(jsonPath("$[0].total").value(500.00))
                .andExpect(jsonPath("$[1].status").value("OPEN"));

        // pagar a fechada não mexe na aberta; o que passar adianta a aberta
        transfer(token, bank, card, "500", today);
        getJson(token, "/api/accounts/" + card)
                .andExpect(jsonPath("$.card.closedInvoice").value(0.00))
                .andExpect(jsonPath("$.card.openInvoice").value(200.00))
                .andExpect(jsonPath("$.card.availableLimit").value(3700.00));
        transfer(token, bank, card, "50", today);
        getJson(token, "/api/accounts/" + card).andExpect(jsonPath("$.card.openInvoice").value(150.00));
    }

    @Test
    void remindsClosedInvoiceUntilPaid() throws Exception {
        String token = registerUser();
        String card = createCard(token);
        var open = InvoicePeriod.containing(LocalDate.now(), 3, 10);
        var closed = InvoicePeriod.of(open.month().minusMonths(1), 3, 10);
        createTransaction(token, "EXPENSE", "1500", open.start().minusDays(1).toString(), card,
                categoryId(token, "EXPENSE", "Compras"));
        java.util.UUID user = accounts.findById(java.util.UUID.fromString(card)).orElseThrow().getUserId();

        scheduler.sendInvoiceReminders(user, closed.dueDate().minusDays(4));
        getJson(token, "/api/notifications").andExpect(jsonPath("$.totalElements").value(0));
        scheduler.sendInvoiceReminders(user, closed.dueDate().minusDays(2));
        scheduler.sendInvoiceReminders(user, closed.dueDate().minusDays(1));
        getJson(token, "/api/notifications").andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].message", org.hamcrest.Matchers.containsString("R$ 1.500,00")));
    }
}
