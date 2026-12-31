package com.devfalco.nummia.investment;

import com.devfalco.nummia.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Criptomoeda com quantidade: o saldo vem da cotação (Mercado Bitcoin simulado, preços fictícios). */
class CryptoIntegrationTest extends IntegrationTest {

    private static HttpServer server;
    private static volatile String price = "400000.00000000";

    @Autowired
    CryptoPriceService crypto;

    @DynamicPropertySource
    static void quotes(DynamicPropertyRegistry registry) throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/tickers", exchange -> {
            boolean known = "symbols=BTC-BRL".equals(exchange.getRequestURI().getQuery()) && price != null;
            byte[] body = (known ? """
                    [{"pair":"BTC-BRL","high":"1","low":"1","vol":"1","last":"%s","date":1}]""".formatted(price)
                    : "{\"code\":\"INVALID\"}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(known ? 200 : 400, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        registry.add("nummia.crypto.enabled", () -> true);
        registry.add("nummia.crypto.base-url", () -> "http://localhost:" + server.getAddress().getPort());
    }

    @AfterAll
    static void stop() {
        server.stop(0);
    }

    @Test
    void balanceFollowsTheQuote() throws Exception {
        String token = registerUser();
        String id = JsonPath.read(postJson(token, "/api/investments", """
                {"name":"Bitcoin","type":"CRYPTO","code":"btc","quantity":0.00123456,"investedAmount":400}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.quantity").value(0.00123456))
                .andExpect(jsonPath("$.balance").value(493.82))
                .andExpect(jsonPath("$.profit").value(93.82))
                .andReturn().getResponse().getContentAsString(), "$.id");

        price = "500000";
        refresh();
        getJson(token, "/api/investments").andExpect(jsonPath("$[0].balance").value(617.28));

        // Sem cotação, fica o último valor; e dá para lançar com o saldo digitado.
        price = null;
        refresh();
        getJson(token, "/api/investments").andExpect(jsonPath("$[0].balance").value(617.28));
        putJson(token, "/api/investments/" + id, """
                {"name":"Bitcoin","type":"CRYPTO","code":"BTC","quantity":0.002}""")
                .andExpect(status().isUnprocessableEntity());
        putJson(token, "/api/investments/" + id, """
                {"name":"Bitcoin","type":"CRYPTO","code":"BTC","quantity":0.002,"balance":900}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(900));

        postJson(token, "/api/investments", "{\"name\":\"CDB\",\"type\":\"FIXED_INCOME\"}")
                .andExpect(status().isUnprocessableEntity());
        postJson(token, "/api/investments", "{\"name\":\"BTC\",\"type\":\"CRYPTO\",\"code\":\"BTC\",\"quantity\":0}")
                .andExpect(status().isBadRequest());
    }

    private void refresh() {
        ((Map<?, ?>) ReflectionTestUtils.getField(crypto, "quotes")).clear();
        crypto.refresh();
    }
}
