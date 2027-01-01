package com.devfalco.nummia.investment.b3;

import com.devfalco.nummia.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Proventos, preço médio e meta ligada à carteira, com dados fictícios. */
class B3MovementTest extends IntegrationTest {

    static final String BUY = "Transferência - Liquidação";
    private static final LocalDate TODAY = LocalDate.now();

    static List<Object> row(String direction, LocalDate date, String kind, String product, Object quantity,
                                    Object price, Object amount) {
        return List.of(direction, date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")), kind, product, "CORRETORA X",
                quantity, price, amount);
    }

    static byte[] movements(List<List<Object>> rows) throws Exception {
        List<List<Object>> all = new ArrayList<>();
        all.add(List.of("Entrada/Saída", "Data", "Movimentação", "Produto", "Instituição", "Quantidade",
                "Preço unitário", "Valor da Operação"));
        all.addAll(rows);
        return B3PositionTest.xlsx(Map.of("Movimentação", all));
    }

    static byte[] position(String ticker, int quantity, int value) throws Exception {
        return B3PositionTest.xlsx(Map.of("Acoes", List.of(
                List.of("Produto", "Instituição", "Código de Negociação", "Quantidade", "Valor Atualizado"),
                List.of(ticker + " - EMPRESA FICTICIA", "CORRETORA X", ticker, quantity, value))));
    }

    private void upload(String token, byte[] file) throws Exception {
        mvc.perform(multipart("/api/investments/import/b3")
                        .file(new MockMultipartFile("file", "b3.xlsx", "application/octet-stream", file))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    private static String asset(String ticker, String field) {
        return "$.assets[?(@.ticker == '%s')].%s".formatted(ticker, field);
    }

    @Test
    void averagePriceFollowsBuysSellsSplitsAndTickerChanges() throws Exception {
        String token = registerUser();
        LocalDate d = TODAY.minusMonths(10);
        upload(token, movements(List.of(
                // 10 a R$ 10 + 10 a R$ 20 = 15; vende 5 (o médio não muda); desdobra em 10x
                row("Credito", d, BUY, "ABCD11 - FUNDO A", 10, 10, 100),
                row("Credito", d.plusDays(1), BUY, "ABCD11 - FUNDO A", 10, 20, 200),
                row("Debito", d.plusDays(2), BUY, "ABCD11 - FUNDO A", 5, 30, 150),
                row("Credito", d.plusDays(3), "Desdobro", "ABCD11 - FUNDO A", 135, "-", "-"),
                row("Credito", d.plusDays(4), "Atualização", "ABCD11 - FUNDO A", 150, "-", "-"),
                // troca de código: 100 viram 80, com o mesmo custo; a fração sai
                row("Credito", d, BUY, "OLDX11 - FUNDO B", 100, 8, 800),
                row("Credito", d.plusDays(5), "Atualização", "NEWX11 - FUNDO C", 80.5, "-", "-"),
                row("Credito", d.plusDays(5), "Atualização", "OLDX11 - FUNDO B", 100, "-", "-"),
                row("Debito", d.plusDays(6), "Fração em Ativos", "NEWX11 - FUNDO C", 0.5, "-", "-"),
                // vendeu mais do que a planilha mostra comprar: falta histórico
                row("Debito", d, BUY, "PART3 - EMPRESA D", 10, 10, 100),
                row("Credito", d.plusDays(1), BUY, "PART3 - EMPRESA D", 10, 10, 100),
                // direito de subscrição e troca de corretora não mexem em nada
                row("Credito", d.plusDays(1), "Direito de Subscrição", "ABCD12 - FUNDO A", 3, "-", "-"),
                row("Debito", d.plusDays(7), "Transferência", "ABCD11 - FUNDO A", 150, "-", "-"),
                row("Credito", d.plusDays(7), "Transferência", "ABCD11 - FUNDO A", 150, "-", "-"))));

        getJson(token, "/api/investments/income")
                .andExpect(status().isOk())
                .andExpect(jsonPath(asset("ABCD11", "quantity")).value(150.0))
                .andExpect(jsonPath(asset("ABCD11", "averagePrice")).value(1.5))
                .andExpect(jsonPath(asset("NEWX11", "quantity")).value(80.0))
                .andExpect(jsonPath(asset("NEWX11", "averagePrice")).value(9.9379)) // 800 / 80,5
                .andExpect(jsonPath(asset("OLDX11", "quantity")).isEmpty())
                .andExpect(jsonPath(asset("ABCD12", "quantity")).isEmpty())
                .andExpect(jsonPath(asset("PART3", "incomplete")).value(true));
        // Nada disso entra no saldo.
        getJson(token, "/api/investments/summary").andExpect(jsonPath("$.totalBalance").value(0));
    }

    @Test
    void incomeIsAveragedAndReimportingDoesNotDouble() throws Exception {
        String token = registerUser();
        getJson(token, "/api/investments/income").andExpect(jsonPath("$.monthlyAverage").doesNotExist());

        List<List<Object>> rows = new ArrayList<>();
        rows.add(row("Credito", TODAY.minusMonths(20), "Rendimento", "ABCD11 - FUNDO A", 10, 100, 1000));
        rows.add(row("Credito", TODAY.minusMonths(20), BUY, "ABCD11 - FUNDO A", 10, 10, 100));
        for (int i = 11; i >= 0; i--) {
            rows.add(row("Credito", TODAY.minusMonths(i), "Rendimento", "ABCD11 - FUNDO A", 10, 1, 10));
        }
        rows.add(row("Credito", TODAY.minusMonths(1), "Juros Sobre Capital Próprio", "WXYZ3 - EMPRESA", 10, 1.4, 14));
        rows.add(row("Debito", TODAY.minusMonths(1), "Dividendo", "WXYZ3 - EMPRESA", 10, 0.2, 2)); // estorno
        for (int round = 0; round < 2; round++) upload(token, movements(rows));

        getJson(token, "/api/investments/income")
                .andExpect(jsonPath("$.last12Months").value(132.0))
                .andExpect(jsonPath("$.monthlyAverage").value(11.0))
                .andExpect(jsonPath("$.months.length()").value(12))
                .andExpect(jsonPath("$.months[11].amount").value(10.0))
                .andExpect(jsonPath(asset("ABCD11", "total")).value(1120.0));

        // Estimativa: R$ 1 por cota todo mês, pela quantidade de hoje.
        getJson(token, "/api/investments/income")
                .andExpect(jsonPath("$.forecast.length()").value(6))
                .andExpect(jsonPath("$.forecast[0].month").value(YearMonth.from(TODAY).plusMonths(1).toString()))
                .andExpect(jsonPath("$.forecast[0].amount").value(10.0))
                .andExpect(jsonPath("$.forecast[0].assets[0].ticker").value("ABCD11"));

        // A Posição ganha o valor aplicado quando a quantidade bate, em qualquer ordem de envio.
        upload(token, position("ABCD11", 10, 120));
        getJson(token, "/api/investments").andExpect(jsonPath("$[0].investedAmount").value(100.0));
        upload(token, position("ABCD11", 12, 144));
        getJson(token, "/api/investments").andExpect(jsonPath("$[0].investedAmount").doesNotExist());
        getJson(token, "/api/investments/income").andExpect(jsonPath(asset("ABCD11", "incomplete")).value(true));

        deleteReq(token, "/api/investments/import/b3").andExpect(status().isNoContent());
        getJson(token, "/api/investments/income").andExpect(jsonPath("$.assets.length()").value(0));
    }

    @Test
    void historyAccumulatesInvestedAndIncomeOnlyForAssetsWithFullHistory() throws Exception {
        String token = registerUser();
        LocalDate first = TODAY.withDayOfMonth(1).minusMonths(3);
        List<List<Object>> rows = new ArrayList<>(List.of(
                row("Credito", first, BUY, "ABCD11 - FUNDO A", 10, 10, 100),
                row("Credito", first.plusMonths(1), "Rendimento", "ABCD11 - FUNDO A", 10, 1, 10),
                row("Credito", first.plusMonths(1), BUY, "ABCD11 - FUNDO A", 10, 20, 200),
                // mês 2 sem nada; no mês 3, vende metade: sai metade do custo, e os proventos ficam
                row("Debito", first.plusMonths(3), BUY, "ABCD11 - FUNDO A", 10, 30, 300),
                row("Credito", first.plusMonths(3), "Rendimento", "ABCD11 - FUNDO A", 20, 1, 20),
                // pagou, mas a compra é anterior à planilha
                row("Credito", first.plusMonths(1), "Dividendo", "WXYZ3 - EMPRESA", 10, 5, 50),
                // vendeu mais do que a planilha mostra comprar
                row("Debito", first.plusMonths(1), BUY, "PART3 - EMPRESA D", 10, 10, 100)));
        upload(token, movements(rows));

        getJson(token, "/api/investments/income")
                .andExpect(jsonPath("$.history.months.length()").value(4))
                .andExpect(jsonPath("$.history.months[0].month").value(YearMonth.from(first).toString()))
                .andExpect(jsonPath("$.history.months[*].invested").value(contains(100.0, 300.0, 300.0, 150.0)))
                .andExpect(jsonPath("$.history.months[*].income").value(contains(0.0, 10.0, 10.0, 30.0)))
                .andExpect(jsonPath("$.history.excluded").value(contains("PART3", "WXYZ3")));

        // A Posição mostra outra quantidade: o custo do ativo não é confiável.
        upload(token, position("ABCD11", 25, 500));
        getJson(token, "/api/investments/income")
                .andExpect(jsonPath("$.history.months[3].invested").value(0.0))
                .andExpect(jsonPath("$.history.months[3].income").value(0.0))
                .andExpect(jsonPath("$.history.excluded").value(contains("ABCD11", "PART3", "WXYZ3")));
    }

    @Test
    void linkedGoalFollowsThePortfolioAndNeedsBothTargets() throws Exception {
        String token = registerUser();
        String body = postJson(token, "/api/goals", """
                {"name":"Renda passiva","targetAmount":1000,"initialAmount":5,"linkedToInvestments":true,
                 "passiveIncomeTarget":20,"autoAmount":50,"autoDay":5}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.currentAmount").value(0))
                .andExpect(jsonPath("$.autoAmount").doesNotExist())
                .andExpect(jsonPath("$.passiveIncome").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        String goal = "/api/goals/" + JsonPath.read(body, "$.id");

        postJson(token, "/api/investments", """
                {"name":"CDB","type":"FIXED_INCOME","balance":1200}""").andExpect(status().isCreated());
        // Só o patrimônio chegou: ainda ativa.
        getJson(token, goal).andExpect(jsonPath("$.currentAmount").value(1200.0))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        postJson(token, goal + "/contributions", "{\"amount\":10}").andExpect(status().isUnprocessableEntity());

        upload(token, movements(List.of(row("Credito", TODAY, "Dividendo", "WXYZ3 - EMPRESA", 10, 2.5, 25))));
        getJson(token, "/api/dashboard").andExpect(status().isOk());
        getJson(token, "/api/goals?status=COMPLETED")
                .andExpect(jsonPath("$[0].passiveIncome").value(25.0))
                .andExpect(jsonPath("$[0].passiveIncomeTarget").value(20.0));
        getJson(token, "/api/goals?status=ACTIVE").andExpect(jsonPath("$.length()").value(0));

        // Um app antigo aberto edita sem conhecer os campos novos: a ligação fica.
        putJson(token, goal, "{\"name\":\"Outra\",\"targetAmount\":5000}")
                .andExpect(jsonPath("$.linkedToInvestments").value(true))
                .andExpect(jsonPath("$.passiveIncomeTarget").value(20.0))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        putJson(token, goal, "{\"name\":\"Outra\",\"targetAmount\":5000,\"linkedToInvestments\":false}")
                .andExpect(jsonPath("$.linkedToInvestments").value(false))
                .andExpect(jsonPath("$.passiveIncomeTarget").doesNotExist());
    }
}
