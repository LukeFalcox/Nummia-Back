package com.devfalco.nummia.investment;

import com.devfalco.nummia.config.NummiaProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Cotação de ações, FIIs e ETFs na brapi. O plano grátis dá 1.000 consultas por mês, um código por vez,
 * com pelo menos 15 minutos de atraso e atualização a cada 30.
 */
@Slf4j
@Component
public class StockQuoteClient {

    /** @param at quando o preço foi negociado, não quando foi consultado */
    public record Quote(BigDecimal price, Instant at) {
    }

    record Response(List<Result> results) {
    }

    record Result(String symbol, BigDecimal regularMarketPrice, Instant regularMarketTime) {
    }

    private final String token;
    private final RestClient restClient;

    public StockQuoteClient(NummiaProperties properties, RestClient.Builder builder) {
        this.token = properties.quotes().token().trim();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        // A pessoa está esperando a tela abrir: melhor sem cotação que demorar.
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.restClient = builder.baseUrl(properties.quotes().baseUrl()).requestFactory(factory)
                .defaultHeader("User-Agent", "Nummia").build();
    }

    public boolean enabled() {
        return !token.isEmpty();
    }

    /** Vazio se o código não existe, a cota do mês acabou ou a API não respondeu. */
    public Optional<Quote> quote(String ticker) {
        try {
            Response response = restClient.get().uri("/quote/{ticker}", ticker)
                    .headers(h -> h.setBearerAuth(token)).retrieve().body(Response.class);
            if (response == null || response.results() == null) return Optional.empty();
            return response.results().stream()
                    .filter(r -> ticker.equals(r.symbol()) && r.regularMarketTime() != null
                            && r.regularMarketPrice() != null && r.regularMarketPrice().signum() > 0)
                    .map(r -> new Quote(r.regularMarketPrice(), r.regularMarketTime())).findFirst();
        } catch (RuntimeException e) {
            log.warn("Cotação de {} indisponível: {}", ticker, e.getMessage());
            return Optional.empty();
        }
    }
}
