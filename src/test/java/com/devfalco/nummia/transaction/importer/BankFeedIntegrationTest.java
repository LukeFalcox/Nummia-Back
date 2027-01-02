package com.devfalco.nummia.transaction.importer;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.UUID;
import com.devfalco.nummia.investment.pluggy.PluggyClient;
import com.devfalco.nummia.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Extrato automático de ponta a ponta, com a Pluggy simulada. Todos os dados são fictícios. */
@TestPropertySource(properties = {
        "nummia.open-finance.personal-email=dona-extrato@nummia.test",
        "nummia.open-finance.open-to-all=false"
})
class BankFeedIntegrationTest extends IntegrationTest {

    private static final LocalDate TODAY = LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo"));
    private static final LocalDate D = TODAY.minusDays(20);

    @MockitoBean
    PluggyClient pluggy;
    @Autowired
    JdbcTemplate jdbc;

    @Test
    void bringsStatementsWithoutRepeatingOrDoubleCounting() throws Exception {
        when(pluggy.enabled()).thenReturn(true);
        when(pluggy.getItem("nu")).thenReturn(item("nu", "Nubank"));
        when(pluggy.getItem("xp")).thenReturn(item("xp", "XP Banking"));
        when(pluggy.listInvestments(any())).thenReturn(List.of());
        when(pluggy.listAccounts("nu")).thenReturn(List.of(account("nu-conta", "BANK", "1-9", "1000.00"),
                account("nu-cartao", "CREDIT", "1234", "250.00")));
        when(pluggy.listAccounts("xp")).thenReturn(List.of(account("xp-zerada", "BANK", "2-9", "0"),
                account("xp-conta", "BANK", "2-9", "310.00")));

        String token = personal();

        // O que ela já tinha, vindo do arquivo do banco, sem cartão cadastrado.
        String bank = JsonPath.read(postJson(token, "/api/accounts", """
                {"name":"Conta do dia a dia","type":"CHECKING","institution":"Nubank","initialBalance":0}""")
                .andReturn().getResponse().getContentAsString(), "$.id");
        String other = categoryId(token, "EXPENSE", "Outras despesas");
        String food = categoryId(token, "EXPENSE", "Alimentação");
        old(token, bank, "EXPENSE", "8.00", D, "Compra no débito - PADARIA SOL", food, null);
        String oldPayment = old(token, bank, "EXPENSE", "100.00", D.plusDays(1), "Pagamento de fatura", other, null);
        old(token, bank, "EXPENSE", "500.00", D.plusDays(2),
                "Transferência enviada pelo Pix - ANA SOUZA LIMA - •••.111.222-•• - XP", other, null);
        old(token, bank, "EXPENSE", "30.00", D.plusDays(3), "Transferência enviada pelo Pix - ZEZE DOCES - 11.222.333/0001-44", food, null);

        List<PluggyClient.Transaction> conta = new ArrayList<>(List.of(
                tx("c1", D, "DEBIT", "-8.00", "Compra no débito|PADARIA SOL", null),
                tx("c2", D.plusDays(1), "DEBIT", "-100.00", "Pagamento de fatura", "05000000"),
                tx("c3", D.plusDays(2), "DEBIT", "-500.00", "Transferência enviada|Ana Souza Lima", "04000000"),
                tx("c4", D.plusDays(3), "DEBIT", "-30.00", "Transferência enviada pelo Pix|ZEZE DOCES", null),
                // novos
                tx("c5", D.plusDays(4), "DEBIT", "-12.00", "Transferência enviada pelo Pix|ZEZE DOCES", "07000000"),
                tx("c6", D.plusDays(5), "DEBIT", "-60.00", "Pagamento de fatura", "05000000"),
                tx("c7", D.plusDays(6), "DEBIT", "-200.00", "Aplicação RDB", "03000000"),
                tx("c8", D.plusDays(7), "CREDIT", "3000.00", "Transferência Recebida|12.345.678 ANA SOUZA LIMA", "05000000"),
                tx("c9", D.plusDays(8), "CREDIT", "40.00", "Valor adicionado na conta por cartão de crédito | Valor adicionado para PIX no Crédito", "05060000"),
                tx("c10", D.plusDays(8), "DEBIT", "-40.00", "Transferência enviada|MERCADO LUA", "10000000"),
                pending("c11", TODAY, "DEBIT", "-999.00", "Pagamento agendado")));
        List<PluggyClient.Transaction> cartao = new ArrayList<>(List.of(
                tx("k1", D.minusDays(10), "DEBIT", "100.00", "Loja Azul", "08000000"),
                tx("k2", D.plusDays(1), "CREDIT", "-100.00", "Pagamento recebido", "05100000"),
                tx("k3", D.plusDays(3), "DEBIT", "60.00", "Loja Verde", "08000000"),
                tx("k4", D.plusDays(6), "CREDIT", "-60.00", "Pagamento recebido", "05100000"),
                pending("k5", D.plusDays(8), "DEBIT", "41.20", "Pagamento de pix"),
                pending("k6", D.plusDays(9), "DEBIT", "23.90", "Musica Mensal"),
                pending("k7", TODAY.plusDays(20), "DEBIT", "77.00", "Loja Azul 2/2")));
        when(pluggy.listTransactions(eq("nu-conta"), any())).thenReturn(conta);
        when(pluggy.listTransactions(eq("nu-cartao"), any())).thenReturn(cartao);
        when(pluggy.listTransactions(eq("xp-conta"), any())).thenReturn(List.of(
                tx("x1", D.plusDays(2), "CREDIT", "500.00", "TED BCO 260 AGE 1 CTA 1 - RECEBIMENTO DE TED - SPB", null),
                tx("x2", D.plusDays(3), "DEBIT", "-200.00", "OPERAÇÕES EM BOLSA PR 01/01/2026 NOTA Nº 1", null),
                tx("x3", D.plusDays(4), "CREDIT", "10.00", "RENDIMENTOS DE CLIENTES ABCD11 S/ 10", "03060000")));

        String outsider = registerUser();
        getJson(outsider, "/api/open-finance/feeds").andExpect(jsonPath("$.length()").value(0));
        postJson(outsider, "/api/open-finance/feeds/sync", "").andExpect(status().isUnprocessableEntity());

        postJson(token, "/api/open-finance/connections", "{\"itemId\":\"nu\"}").andExpect(status().isCreated());
        postJson(token, "/api/open-finance/connections", "{\"itemId\":\"xp\"}").andExpect(status().isCreated());

        String feeds = body(token, "/api/open-finance/feeds");
        assertThat(JsonPath.<List<String>>read(feeds, "$[*].institution")).containsExactly("Nubank", "Nubank", "XP Banking", "XP Banking");
        assertThat(JsonPath.<String>read(feeds, "$[0].suggestion.accountId")).isEqualTo(bank);
        assertThat(JsonPath.<String>read(feeds, "$[1].suggestion.newName")).isEqualTo("Cartão Nubank");
        assertThat(JsonPath.<String>read(feeds, "$[2].suggestion.newType")).isEqualTo("INVESTMENT");
        assertThat(JsonPath.<Boolean>read(feeds, "$[2].suggestion.enable")).isTrue();
        assertThat(JsonPath.<Boolean>read(feeds, "$[3].suggestion.enable")).isFalse();
        String nuConta = JsonPath.read(feeds, "$[0].id"), nuCartao = JsonPath.read(feeds, "$[1].id"), xp = JsonPath.read(feeds, "$[2].id");
        String everything = """
                {"feeds":[{"feedId":"%s"},{"feedId":"%s","accountId":"%s"},{"feedId":"%s"}]}""".formatted(nuCartao, nuConta, bank, xp);

        // Cartão não pode cair numa conta corrente.
        postJson(token, "/api/open-finance/feeds/activate", """
                {"feeds":[{"feedId":"%s","accountId":"%s"}]}""".formatted(nuCartao, bank)).andExpect(status().isUnprocessableEntity());

        postJson(token, "/api/open-finance/feeds/activate", everything).andExpect(status().isOk())
                // conta: 6 novos; cartão: loja azul, loja verde, pix, música; XP: 3
                .andExpect(jsonPath("$.created").value(13))
                // o pagamento novo da fatura, visto dos dois lados, não conta como repetido
                .andExpect(jsonPath("$.matched").value(4))
                .andExpect(jsonPath("$.converted").value(1));

        // Pagamentos de fatura, dos dois jeitos, são transferências da conta para o cartão.
        assertThat(descriptions(token, "type=TRANSFER")).containsExactlyInAnyOrder("Pagamento de fatura", "Pagamento de fatura");
        getJson(token, "/api/transactions/" + oldPayment).andExpect(jsonPath("$.type").value("TRANSFER"));

        String all = body(token, "/api/transactions?size=100");
        assertThat(own(all)).containsExactlyInAnyOrder(
                // já existia, sem marca: a entrada na corretora mostrou que era para ela mesma
                "Transferência enviada pelo Pix - ANA SOUZA LIMA - •••.111.222-•• - XP",
                "Aplicação RDB", "Valor adicionado na conta por cartão de crédito - Valor adicionado para PIX no Crédito",
                "Pagamento de pix", "TED BCO 260 AGE 1 CTA 1 - RECEBIMENTO DE TED - SPB",
                "OPERAÇÕES EM BOLSA PR 01/01/2026 NOTA Nº 1",
                // receita de investimentos
                "RENDIMENTOS DE CLIENTES ABCD11 S/ 10");
        // A mesma pessoa já tinha categoria para este recebedor, com outro texto em volta.
        assertThat(JsonPath.<List<String>>read(all, "$.content[?(@.amount == 12.0)].category.name")).containsExactly("Alimentação");
        assertThat(JsonPath.<List<String>>read(all, "$.content[?(@.description == 'Loja Azul')].category.name")).containsExactly("Compras");

        // Saldos: o da corretora bate com o do banco; o do cartão é a fatura aberta, sem as parcelas futuras.
        assertThat(balance(token, "XP Banking")).isEqualByComparingTo("310.00");
        assertThat(balance(token, "Cartão Nubank")).isEqualByComparingTo("-65.10");
        // A que já existia também passa a seguir o banco, mesmo sem ter o histórico inteiro.
        assertThat(balance(token, "Conta do dia a dia")).isEqualByComparingTo("1000.00");

        // De novo: nada muda.
        postJson(token, "/api/open-finance/feeds/sync", "").andExpect(jsonPath("$.created").value(0))
                .andExpect(jsonPath("$.matched").value(0));

        // Apagado no Nummia não volta. Valor da fatura aberta muda; compra que não se confirmou some.
        String zeze = JsonPath.<List<String>>read(all, "$.content[?(@.amount == 12.0)].id").getFirst();
        deleteReq(token, "/api/transactions/" + zeze).andExpect(status().isNoContent());
        cartao.removeIf(t -> t.id().equals("k6") || t.id().equals("k5"));
        cartao.add(pending("k5", D.plusDays(8), "DEBIT", "41.30", "Pagamento de pix"));
        postJson(token, "/api/open-finance/feeds/sync", "").andExpect(jsonPath("$.created").value(0));
        assertThat(descriptions(token, "search=Musica")).isEmpty();
        assertThat(balance(token, "Cartão Nubank")).isEqualByComparingTo("-41.30");
        assertThat(balance(token, "Conta do dia a dia")).isEqualByComparingTo("1000.00");

        // Autorização refeita: a conta e todos os lançamentos voltam com outros ids.
        when(pluggy.listAccounts("nu")).thenReturn(List.of(account("nu-conta-b", "BANK", "1-9", "1000.00"),
                account("nu-cartao-b", "CREDIT", "1234", "250.00")));
        when(pluggy.listTransactions(eq("nu-conta-b"), any())).thenReturn(renamed(conta));
        when(pluggy.listTransactions(eq("nu-cartao-b"), any())).thenReturn(renamed(cartao));
        postJson(token, "/api/open-finance/feeds/sync", "").andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(0));

        // Desligar apagando devolve tudo como estava.
        deleteReq(token, "/api/open-finance/feeds/" + nuCartao + "?removeTransactions=true").andExpect(status().isNoContent());
        getJson(token, "/api/transactions/" + oldPayment).andExpect(jsonPath("$.type").value("EXPENSE"))
                .andExpect(jsonPath("$.category.name").value("Outras despesas"));
        deleteReq(token, "/api/open-finance/feeds/" + nuConta + "?removeTransactions=true").andExpect(status().isNoContent());
        deleteReq(token, "/api/open-finance/feeds/" + xp + "?removeTransactions=true").andExpect(status().isNoContent());
        getJson(token, "/api/transactions?size=100").andExpect(jsonPath("$.content.length()").value(4));

        // Religar traz tudo outra vez, ainda sem repetir os quatro.
        postJson(token, "/api/open-finance/feeds/activate", """
                {"feeds":[{"feedId":"%s","accountId":"%s"}]}""".formatted(nuConta, bank))
                .andExpect(jsonPath("$.matched").value(4)).andExpect(jsonPath("$.created").value(6));

        // Desligar a conta antes do cartão também não deixa o pagamento da fatura para trás.
        postJson(token, "/api/open-finance/feeds/activate", """
                {"feeds":[{"feedId":"%s"}]}""".formatted(nuCartao)).andExpect(status().isOk());
        deleteReq(token, "/api/open-finance/feeds/" + nuConta + "?removeTransactions=true").andExpect(status().isNoContent());
        deleteReq(token, "/api/open-finance/feeds/" + nuCartao + "?removeTransactions=true").andExpect(status().isNoContent());
        getJson(token, "/api/transactions?size=100").andExpect(jsonPath("$.content.length()").value(4));
    }

    @Test
    void recognizesTheAccountThatAlreadyHasTheStatementEvenWithoutTheBankName() throws Exception {
        when(pluggy.enabled()).thenReturn(true);
        when(pluggy.getItem(any())).thenAnswer(i -> item(i.getArgument(0), "Nubank"));
        when(pluggy.listInvestments(any())).thenReturn(List.of());
        when(pluggy.listAccounts("nu2")).thenReturn(List.of(account("n2-conta", "BANK", "0001/2", "500.00"),
                // R$ 100 usados do limite, e R$ 40 deles são parcela que só cai depois.
                new PluggyClient.Account("n2-cartao", "CREDIT", null, "gold", null, "6666", new BigDecimal("100.00"), "BRL",
                        new PluggyClient.CreditData(null, null, new BigDecimal("1000.00"), new BigDecimal("900.00")))));
        LocalDate d = TODAY.minusDays(20);
        when(pluggy.listTransactions(eq("n2-conta"), any())).thenReturn(List.of(
                tx("a1", d, "CREDIT", "3000.00", "Transferência Recebida|12.345.678 ANA SOUZA LIMA", null),
                tx("a2", d.plusDays(1), "DEBIT", "-20.00", "Compra no débito|PADARIA SOL", null),
                tx("a3", d.plusDays(2), "DEBIT", "-90.00", "Pagamento de fatura", "05000000"),
                tx("a4", d.plusDays(3), "CREDIT", "50.00", "Transferência Recebida|Bia Souza", null),
                tx("a5", d.plusDays(12), "CREDIT", "70.00", "Transferência Recebida|Bia Souza", null)));
        when(pluggy.listTransactions(eq("n2-cartao"), any())).thenReturn(List.of(
                tx("b1", d.minusDays(5), "DEBIT", "90.00", "Loja Azul", null),
                tx("b2", d.plusDays(2), "CREDIT", "-90.00", "Pagamento recebido", null),
                tx("b3", d.plusDays(4), "DEBIT", "60.00", "Loja Verde", null),
                pending("b4", TODAY.plusDays(15), "DEBIT", "40.00", "Loja Roxa 2/2")));

        String token = personal();
        String bank = JsonPath.read(postJson(token, "/api/accounts", """
                {"name":"Conta bancária","type":"CHECKING","initialBalance":12000}""")
                .andReturn().getResponse().getContentAsString(), "$.id");
        String in = categoryId(token, "INCOME", "Outras receitas"), out = categoryId(token, "EXPENSE", "Outras despesas");
        postJson(token, "/api/open-finance/connections", "{\"itemId\":\"nu2\"}").andExpect(status().isCreated());
        String none = body(token, "/api/open-finance/feeds");
        assertThat(JsonPath.<List<String>>read(none, "$[*].suggestion.accountId")).isEmpty();
        String conta = JsonPath.read(none, "$[0].id"), cartao = JsonPath.read(none, "$[1].id");

        // Ligado numa conta nova com o extrato também na "Conta bancária": tudo em dobro.
        String fresh = """
                {"feeds":[{"feedId":"%s"},{"feedId":"%s"}]}""".formatted(conta, cartao);
        postJson(token, "/api/open-finance/feeds/activate", fresh).andExpect(status().isOk());
        assertThat(JsonPath.<List<Object>>read(body(token, "/api/open-finance/feeds"), "$[*].duplicate")).isEmpty();
        postJson(token, "/api/open-finance/feeds/" + conta + "/merge", "").andExpect(status().isUnprocessableEntity());
        old(token, bank, "INCOME", "3000.00", d, "Transferência Recebida - 12.345.678 ANA SOUZA LIMA - 12.345.678/0001-10", in, null);
        old(token, bank, "EXPENSE", "20.00", d.plusDays(1), "Compra no débito - PADARIA SOL", out, null);
        String payment = old(token, bank, "EXPENSE", "90.00", d.plusDays(2), "Pagamento de fatura", out, null);
        old(token, bank, "INCOME", "50.00", d.plusDays(3), "Transferência Recebida - Bia Souza", in, null);

        assertThat(descriptions(token, "type=INCOME")).hasSize(5);
        // Arquivar a repetida tira o saldo dela, mas os lançamentos seguem nos totais: o aviso continua.
        archive(bank, true);
        String twice = body(token, "/api/open-finance/feeds");
        assertThat(JsonPath.<String>read(twice, "$[0].duplicate.accountName")).isEqualTo("Conta bancária");

        // Um clique junta tudo na conta que já existia, com o cartão no mesmo lugar, e arquiva a que sobrou.
        postJson(token, "/api/open-finance/feeds/" + conta + "/merge", "").andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(3)).andExpect(jsonPath("$.converted").value(1));
        assertThat(descriptions(token, "type=INCOME")).hasSize(3);
        getJson(token, "/api/transactions/" + payment).andExpect(jsonPath("$.type").value("TRANSFER"));
        assertThat(JsonPath.<List<String>>read(body(token, "/api/accounts"), "$[*].name"))
                .containsExactlyInAnyOrder("Cartão Nubank", "Conta bancária");
        String once = body(token, "/api/open-finance/feeds");
        assertThat(JsonPath.<List<Object>>read(once, "$[*].duplicate")).isEmpty();
        assertThat(JsonPath.<String>read(once, "$[0].accountId")).isEqualTo(bank);
        String card = JsonPath.read(once, "$[1].accountId");

        // O saldo inicial de R$ 12 mil estava errado: agora vale o do banco, menos o que se deve no cartão.
        assertThat(balance(token, "Conta bancária")).isEqualByComparingTo("500.00");
        assertThat(balance(token, "Cartão Nubank")).isEqualByComparingTo("-60.00");
        getJson(token, "/api/dashboard").andExpect(jsonPath("$.summary.totalBalance").value(440.0))
                .andExpect(jsonPath("$.summary.accountsBalance").value(500.0))
                .andExpect(jsonPath("$.summary.cardsBalance").value(-60.0));

        // Um gasto lançado à mão depois do que o banco mandou conta por cima.
        old(token, bank, "EXPENSE", "5.00", TODAY, "Café", out, null);
        postJson(token, "/api/open-finance/feeds/sync", "").andExpect(status().isOk());
        assertThat(balance(token, "Conta bancária")).isEqualByComparingTo("495.00");

        // Desligou e quer ligar de novo: a tela sugere a conta certa, e a API não aceita outra.
        for (String f : List.of(conta, cartao)) {
            deleteReq(token, "/api/open-finance/feeds/" + f + "?removeTransactions=true").andExpect(status().isNoContent());
        }
        assertThat(descriptions(token, "type=INCOME")).hasSize(2);
        assertThat(JsonPath.<String>read(body(token, "/api/open-finance/feeds"), "$[0].suggestion.accountId")).isEqualTo(bank);
        postJson(token, "/api/open-finance/feeds/activate", fresh).andExpect(status().isUnprocessableEntity());
        archive(bank, true);
        postJson(token, "/api/open-finance/feeds/activate", fresh).andExpect(status().isUnprocessableEntity());
        archive(bank, false);
        postJson(token, "/api/open-finance/feeds/activate", """
                {"feeds":[{"feedId":"%s","accountId":"%s"},{"feedId":"%s","accountId":"%s"}]}"""
                .formatted(conta, bank, cartao, card)).andExpect(status().isOk());
        assertThat(descriptions(token, "type=INCOME")).hasSize(3);
    }

    private void archive(String account, boolean archived) {
        jdbc.update("update accounts set archived = ? where id = ?", archived, UUID.fromString(account));
    }

    /** Uma pessoa nova com o e-mail do MeuPluggy, que só um usuário pode ter. */
    private String personal() throws Exception {
        jdbc.update("update users set email = ? where email = 'dona-extrato@nummia.test'", UUID.randomUUID() + "@nummia.test");
        return JsonPath.read(mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"admin","email":"dona-extrato@nummia.test","password":"senha1234"}"""))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.accessToken");
    }

    private String body(String token, String url) throws Exception {
        return getJson(token, url).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }

    private List<String> descriptions(String token, String filter) throws Exception {
        return JsonPath.read(body(token, "/api/transactions?size=100&" + filter), "$.content[*].description");
    }

    private static List<String> own(String all) {
        return JsonPath.<List<Map<String, Object>>>read(all, "$.content[*]").stream()
                .filter(t -> Boolean.TRUE.equals(t.get("ownMoney"))).map(t -> (String) t.get("description")).toList();
    }

    private BigDecimal balance(String token, String account) throws Exception {
        Object value = JsonPath.<List<Object>>read(body(token, "/api/accounts"),
                "$[?(@.name == '" + account + "')].currentBalance").getFirst();
        return new BigDecimal(value.toString());
    }

    private String old(String token, String account, String type, String amount, LocalDate date, String description,
                       String category, Boolean own) throws Exception {
        return JsonPath.read(postJson(token, "/api/transactions", """
                {"type":"%s","amount":%s,"description":"%s","date":"%s","accountId":"%s","categoryId":"%s","ownMoney":%s}"""
                .formatted(type, amount, description, date, account, category, own))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private static List<PluggyClient.Transaction> renamed(List<PluggyClient.Transaction> list) {
        return list.stream().map(t -> new PluggyClient.Transaction(t.id() + "-b", t.description(), t.amount(), null,
                t.currencyCode(), t.date(), t.type(), t.status(), t.categoryId(), null)).toList();
    }

    private static PluggyClient.Item item(String id, String institution) {
        return new PluggyClient.Item(id, new PluggyClient.Connector(1, institution, null, null), "UPDATED", "SUCCESS", null, null);
    }

    private static PluggyClient.Account account(String id, String type, String number, String balance) {
        return new PluggyClient.Account(id, type, null, "Conta " + id, null, number, new BigDecimal(balance), "BRL", null);
    }

    private static PluggyClient.Transaction tx(String id, LocalDate date, String type, String amount, String description,
                                               String category) {
        return new PluggyClient.Transaction(id, description, new BigDecimal(amount), null, "BRL",
                date + "T03:00:00.000Z", type, "POSTED", category, null);
    }

    private static PluggyClient.Transaction pending(String id, LocalDate date, String type, String amount, String description) {
        return new PluggyClient.Transaction(id, description, new BigDecimal(amount), null, "BRL",
                date + "T03:00:00.000Z", type, "PENDING", null, null);
    }
}
