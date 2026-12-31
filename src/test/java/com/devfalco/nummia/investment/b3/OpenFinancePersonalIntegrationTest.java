package com.devfalco.nummia.investment.b3;

import com.devfalco.nummia.investment.InvestmentService;
import com.devfalco.nummia.investment.pluggy.PluggyClient;
import com.devfalco.nummia.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.devfalco.nummia.investment.b3.B3MovementTest.BUY;
import static com.devfalco.nummia.investment.b3.B3MovementTest.movements;
import static com.devfalco.nummia.investment.b3.B3MovementTest.position;
import static com.devfalco.nummia.investment.b3.B3MovementTest.row;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Uma única conta conecta a própria carteira pelo código do MeuPluggy; as outras não veem nada. */
@TestPropertySource(properties = {
        "nummia.open-finance.personal-email=dona-meupluggy@nummia.test",
        "nummia.open-finance.open-to-all=false",
        "nummia.billing.free-max-open-finance-connections=0"
})
class OpenFinancePersonalIntegrationTest extends IntegrationTest {

    @MockitoBean
    PluggyClient pluggy;

    @Autowired
    InvestmentService investments;

    @Test
    void onlyThePersonalAccountConnectsWithTheCode() throws Exception {
        when(pluggy.enabled()).thenReturn(true);
        when(pluggy.getItem("codigo-1")).thenReturn(item("codigo-1", "UPDATED"));
        when(pluggy.getItem("codigo-2")).thenReturn(item("codigo-2", "UPDATED"));
        when(pluggy.listInvestments("codigo-1")).thenReturn(List.of(stock("inv-1", 10, "120")));
        when(pluggy.listInvestments("codigo-2")).thenReturn(List.of(stock("inv-9", 10, "130")));

        String other = registerUser();
        getJson(other, "/api/open-finance/status")
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.personal").value(false));
        postJson(other, "/api/open-finance/connections", "{\"itemId\":\"codigo-1\"}")
                .andExpect(status().isUnprocessableEntity());
        postJson(other, "/api/open-finance/connect-token", "{}").andExpect(status().isUnprocessableEntity());
        verify(pluggy, never()).createConnectToken(any(), any());

        // O e-mail é comparado sem diferenciar maiúsculas; o plano Grátis (0 conexões) não atrapalha.
        String token = JsonPath.read(mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Dona","email":"Dona-MeuPluggy@nummia.test","password":"senha1234"}"""))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.accessToken");
        getJson(token, "/api/open-finance/status")
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.personal").value(true))
                .andExpect(jsonPath("$.canConnect").value(true));

        // Já tinha as duas planilhas da B3.
        LocalDate d = LocalDate.now().minusMonths(2);
        upload(token, movements(List.of(
                row("Credito", d, BUY, "ABCD11 - FUNDO A", 10, 10, 100),
                row("Credito", d.plusDays(5), "Rendimento", "ABCD11 - FUNDO A", 10, 1, 10))));
        upload(token, position("ABCD11", 10, 120));

        String connectionId = JsonPath.read(postJson(token, "/api/open-finance/connections", "{\"itemId\":\" codigo-1 \"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.investments").value(1))
                .andReturn().getResponse().getContentAsString(), "$.id");

        // Tirar a Posição da B3 deixa só o que veio do MeuPluggy, com os proventos e o preço médio.
        deleteReq(token, "/api/investments/import/b3/positions").andExpect(status().isNoContent());
        getJson(token, "/api/investments")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].source").value("OPEN_FINANCE"))
                .andExpect(jsonPath("$[0].investedAmount").value(100.0));
        getJson(token, "/api/investments/income")
                .andExpect(jsonPath("$.assets[0].averagePrice").value(10.0))
                .andExpect(jsonPath("$.assets[0].incomplete").value(false))
                .andExpect(jsonPath("$.assets[0].total").value(10.0));

        // Autorização vencida: a Pluggy não devolve nada, e a carteira não some.
        when(pluggy.getItem("codigo-1")).thenReturn(item("codigo-1", "LOGIN_ERROR"));
        when(pluggy.listInvestments("codigo-1")).thenReturn(List.of());
        postJson(token, "/api/open-finance/connections/" + connectionId + "/sync", "")
                .andExpect(jsonPath("$.status").value("LOGIN_ERROR"))
                .andExpect(jsonPath("$.investments").value(1));

        // Renovou e o código mudou: a mesma conexão segue, sem duplicar.
        postJson(token, "/api/open-finance/connections", """
                {"itemId":"codigo-2","connectionId":"%s"}""".formatted(connectionId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(connectionId));
        getJson(token, "/api/open-finance/connections").andExpect(jsonPath("$.length()").value(1));
        getJson(token, "/api/investments")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].balance").value(130.0));

        // Segundo banco: entra ao lado do primeiro, sem os CDBs já resgatados.
        when(pluggy.getItem("codigo-banco")).thenReturn(new PluggyClient.Item("codigo-banco",
                new PluggyClient.Connector(1, "Nubank", null, null), "UPDATED", "SUCCESS", null, null));
        when(pluggy.listInvestments("codigo-banco")).thenReturn(List.of(cdb("cdb-1", "50", "ACTIVE"),
                cdb("cdb-2", "0", "TOTAL_WITHDRAWAL")));
        String bankId = JsonPath.read(postJson(token, "/api/open-finance/connections", "{\"itemId\":\"codigo-banco\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.investments").value(1))
                .andReturn().getResponse().getContentAsString(), "$.id");
        getJson(token, "/api/open-finance/connections").andExpect(jsonPath("$.length()").value(2));
        getJson(token, "/api/investments/summary").andExpect(jsonPath("$.totalBalance").value(180.0));

        // O extrato do banco conectado não cria o mesmo RDB de novo; o de outro banco cria.
        String userId = JsonPath.read(getJson(token, "/api/users/me").andReturn().getResponse().getContentAsString(), "$.id");
        investments.applyStatementMovements(UUID.fromString(userId),
                Map.of("RDB Nubank", BigDecimal.TEN, "RDB Outro Banco", BigDecimal.ONE));
        getJson(token, "/api/investments/summary").andExpect(jsonPath("$.totalBalance").value(181.0));
        deleteReq(token, "/api/open-finance/connections/" + bankId).andExpect(status().isNoContent());

        // Desconectar não apaga a autorização no MeuPluggy: quem cuida dela é a própria pessoa.
        deleteReq(token, "/api/open-finance/connections/" + connectionId).andExpect(status().isNoContent());
        verify(pluggy, never()).deleteItem(any());
        getJson(token, "/api/investments")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("RDB Outro Banco"));
    }

    private void upload(String token, byte[] file) throws Exception {
        mvc.perform(multipart("/api/investments/import/b3")
                        .file(new MockMultipartFile("file", "b3.xlsx", "application/octet-stream", file))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    private static PluggyClient.Item item(String id, String status) {
        return new PluggyClient.Item(id, new PluggyClient.Connector(200, "MeuPluggy", null, null), status, "SUCCESS",
                null, null);
    }

    private static PluggyClient.Investment stock(String id, int quantity, String balance) {
        return new PluggyClient.Investment(id, "FUNDO A", "ABCD11", "EQUITY", "REAL_ESTATE_FUND",
                new BigDecimal(balance), null, null, BigDecimal.valueOf(quantity), null, null, null, null, null,
                "ACTIVE", null, null);
    }

    private static PluggyClient.Investment cdb(String id, String balance, String status) {
        return new PluggyClient.Investment(id, "CDB - NU FINANCEIRA S.A.", null, "FIXED_INCOME", "CDB",
                new BigDecimal(balance), new BigDecimal(balance), null, BigDecimal.ONE, null, null,
                BigDecimal.valueOf(115), "CDI", "2030-01-01", status, null, null);
    }
}
