package com.devfalco.nummia.investment;

import com.devfalco.nummia.config.NummiaProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Optional;

/** Último preço em reais nos dados públicos do Mercado Bitcoin (um pedido por segundo, sem chave). */
@Slf4j
@Component
public class CryptoPriceClient {

    record Ticker(String pair, BigDecimal last) {
    }

    private final boolean enabled;
    private final RestClient restClient;

    public CryptoPriceClient(NummiaProperties properties, RestClient.Builder builder) {
        this.enabled = properties.crypto().enabled();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = builder.baseUrl(properties.crypto().baseUrl()).requestFactory(factory)
                .defaultHeader("User-Agent", "Nummia").build();
    }

    /** Vazio se a moeda não existe, a API não respondeu ou a cotação está desligada. */
    public Optional<BigDecimal> priceInReais(String symbol) {
        if (!enabled) return Optional.empty();
        String pair = symbol + "-BRL";
        try {
            Ticker[] tickers = restClient.get().uri("/tickers?symbols={pair}", pair).retrieve().body(Ticker[].class);
            if (tickers == null) return Optional.empty();
            for (Ticker t : tickers) {
                if (pair.equals(t.pair()) && t.last() != null && t.last().signum() > 0) return Optional.of(t.last());
            }
        } catch (RuntimeException e) {
            log.warn("Cotação de {} indisponível: {}", pair, e.getMessage());
        }
        return Optional.empty();
    }
}
