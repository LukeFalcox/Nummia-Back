package com.devfalco.nummia.investment;

import com.devfalco.nummia.investment.pluggy.PluggyClient;
import com.devfalco.nummia.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.util.List;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InvestmentIntegrationTest extends IntegrationTest {

    @MockitoBean
    PluggyClient pluggy;

    @BeforeEach
    void setUp() {
        when(pluggy.enabled()).thenReturn(true);
    }

    @Test
    void manualInvestmentsAndSummary() throws Exception {
        String token = registerUser();
        String body = postJson(token, "/api/investments", """
                {"name":"CDB Banco X","type":"FIXED_INCOME","subtype":"CDB","balance":1100,"investedAmount":1000,
                 "annualRate":110,"rateType":"CDI","dueDate":"2028-01-10"}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.source").value("MANUAL"))
                .andExpect(jsonPath("$.profit").value(100))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(body, "$.id");
        postJson(token, "/api/investments", """
                {"name":"PETR4","type":"EQUITY","balance":900}""")
                .andExpect(status().isCreated());

        getJson(token, "/api/investments/summary")
                .andExpect(jsonPath("$.totalBalance").value(2000))
                .andExpect(jsonPath("$.totalInvested").value(1000))
                .andExpect(jsonPath("$.profit").value(100))
                .andExpect(jsonPath("$.profitPercent").value(10))
                .andExpect(jsonPath("$.byType[0].type").value("FIXED_INCOME"))
                .andExpect(jsonPath("$.byType[0].percent").value(55));

        putJson(token, "/api/investments/" + id, """
                {"name":"CDB Banco X","type":"FIXED_INCOME","balance":1200,"investedAmount":1000}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profit").value(200));
        deleteReq(token, "/api/investments/" + id).andExpect(status().isNoContent());
        getJson(token, "/api/investments").andExpect(jsonPath("$.length()").value(1));

        // outra pessoa não vê nem apaga
        String other = registerUser();
        getJson(other, "/api/investments").andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void connectsThroughOpenFinanceAndSyncs() throws Exception {
        String token = registerUser();
        String userId = JsonPath.read(getJson(token, "/api/users/me").andReturn().getResponse().getContentAsString(), "$.id");
        String itemId = "item-" + userId;

        when(pluggy.createConnectToken(eq(userId), isNull())).thenReturn("connect-token");
        postJson(token, "/api/open-finance/connect-token", "{}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("connect-token"));

        when(pluggy.getItem(itemId)).thenReturn(item(itemId, userId, "UPDATED"));
        when(pluggy.listInvestments(itemId)).thenReturn(List.of(
                investment("inv-1", "Tesouro Selic 2029", "FIXED_INCOME", "TREASURY", "5000", "4500", null),
                investment("inv-2", "Fundo Y", "MUTUAL_FUND", null, "2000", null, null),
                investment("inv-3", "Resgatado", "EQUITY", null, "0", null, "TOTAL_WITHDRAWAL")));

        String body = postJson(token, "/api/open-finance/connections", """
                {"itemId":"%s"}""".formatted(itemId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.institution").value("Banco Teste"))
                .andExpect(jsonPath("$.primaryColor").value("#00AA00"))
                .andExpect(jsonPath("$.investments").value(2))
                .andReturn().getResponse().getContentAsString();
        String connectionId = JsonPath.read(body, "$.id");

        String list = getJson(token, "/api/investments")
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].source").value("OPEN_FINANCE"))
                .andExpect(jsonPath("$[0].name").value("Tesouro Selic 2029"))
                .andExpect(jsonPath("$[0].profit").value(500))
                .andReturn().getResponse().getContentAsString();
        String importedId = JsonPath.read(list, "$[0].id");

        // não dá para editar à mão o que vem do Open Finance
        putJson(token, "/api/investments/" + importedId, """
                {"name":"X","type":"OTHER","balance":1}""")
                .andExpect(status().isUnprocessableEntity());

        // nova sincronização: um some, o outro muda de saldo e mantém o id
        when(pluggy.listInvestments(itemId)).thenReturn(List.of(
                investment("inv-1", "Tesouro Selic 2029", "FIXED_INCOME", "TREASURY", "5100", "4500", null)));
        postJson(token, "/api/open-finance/connections/" + connectionId + "/sync", "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.investments").value(1));
        getJson(token, "/api/investments")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(importedId))
                .andExpect(jsonPath("$[0].balance").value(5100));

        // reconectar gera token no modo de atualização do item
        when(pluggy.createConnectToken(eq(userId), eq(itemId))).thenReturn("update-token");
        postJson(token, "/api/open-finance/connect-token", """
                {"connectionId":"%s"}""".formatted(connectionId))
                .andExpect(jsonPath("$.updateItemId").value(itemId));

        // outra pessoa não consegue registrar o item nem mexer na conexão
        String other = registerUser();
        postJson(other, "/api/open-finance/connections", """
                {"itemId":"%s"}""".formatted(itemId))
                .andExpect(status().isNotFound());
        deleteReq(other, "/api/open-finance/connections/" + connectionId).andExpect(status().isNotFound());

        deleteReq(token, "/api/open-finance/connections/" + connectionId).andExpect(status().isNoContent());
        verify(pluggy).deleteItem(itemId);
        getJson(token, "/api/investments").andExpect(jsonPath("$.length()").value(0));
        getJson(token, "/api/open-finance/connections").andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void statusReportsWhenOpenFinanceIsOff() throws Exception {
        when(pluggy.enabled()).thenReturn(false);
        String token = registerUser();
        getJson(token, "/api/open-finance/status")
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.canConnect").value(true));
    }

    private static PluggyClient.Item item(String id, String clientUserId, String status) {
        return new PluggyClient.Item(id, new PluggyClient.Connector(1, "Banco Teste", "https://x/logo.png", "00AA00"),
                status, "SUCCESS", clientUserId, null);
    }

    private static PluggyClient.Investment investment(String id, String name, String type, String subtype,
                                                      String balance, String original, String status) {
        return new PluggyClient.Investment(id, name, null, type, subtype, new BigDecimal(balance), null,
                original == null ? null : new BigDecimal(original), null, null, null, null, null,
                "2029-03-01T00:00:00.000Z", status, null, null);
    }
}
