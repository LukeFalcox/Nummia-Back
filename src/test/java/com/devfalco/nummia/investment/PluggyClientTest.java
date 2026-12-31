package com.devfalco.nummia.investment;

import com.devfalco.nummia.config.NummiaProperties;
import com.devfalco.nummia.investment.pluggy.PluggyClient;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** A paginação por cursor de /v2/transactions, contra um servidor local. */
class PluggyClientTest {

    @Test
    void followsTheCursorWithoutReencodingIt() throws Exception {
        List<String> queries = new ArrayList<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String query = String.valueOf(exchange.getRequestURI().getRawQuery());
            String body;
            if (path.equals("/auth")) {
                body = "{\"apiKey\":\"k\"}";
            } else {
                queries.add(path + "?" + query);
                body = query.contains("after=")
                        ? "{\"results\":[{\"id\":\"t2\",\"amount\":2,\"type\":\"CREDIT\"}],\"next\":null}"
                        : "{\"results\":[{\"id\":\"t1\",\"amount\":-1.5,\"type\":\"DEBIT\",\"extra\":{\"x\":1}}],"
                        + "\"next\":\"?accountId=acc&after=YWJj%3D%3D\"}";
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        try {
            NummiaProperties properties = mock(NummiaProperties.class);
            when(properties.openFinance()).thenReturn(new NummiaProperties.OpenFinance("id", "secret",
                    "http://127.0.0.1:" + server.getAddress().getPort(), false, null, false));
            var list = new PluggyClient(properties, RestClient.builder()).listTransactions("acc", LocalDate.of(2026, 1, 2));
            assertThat(list).extracting(PluggyClient.Transaction::id).containsExactly("t1", "t2");
            assertThat(queries).containsExactly("/v2/transactions?accountId=acc&dateFrom=2026-01-02",
                    "/v2/transactions?accountId=acc&after=YWJj%3D%3D");
        } finally {
            server.stop(0);
        }
    }
}
