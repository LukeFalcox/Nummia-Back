package com.devfalco.nummia.investment.news;

import com.devfalco.nummia.config.NummiaProperties;
import com.devfalco.nummia.investment.InvestmentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Component
@RequiredArgsConstructor
public class InvestmentNewsScheduler {

    private static final ZoneId BRAZIL = ZoneId.of("America/Sao_Paulo");
    static final Duration REFRESH_EVERY = Duration.ofHours(1);
    private static final Duration TICKER_EVERY = Duration.ofDays(1);
    private static final int TICKERS_PER_RUN = 10;

    private final NewsFeedClient client;
    private final InvestmentNewsService service;
    private final InvestmentRepository investments;
    private final NummiaProperties properties;
    private final Map<String, Instant> tickerChecks = new ConcurrentHashMap<>();
    private Instant lastSuccess = Instant.EPOCH;

    /** Busca de hora em hora. Se nenhum feed responder, tenta de novo a cada 15 min. */
    @Scheduled(initialDelayString = "PT1M", fixedDelayString = "PT15M")
    public void refresh() {
        if (!properties.news().enabled() || lastSuccess.plus(REFRESH_EVERY).isAfter(Instant.now())) return;
        try {
            int saved = service.save(client.latest());
            lastSuccess = Instant.now();
            log.info("Notícias de investimentos: {} nova(s)", saved);
        } catch (IOException | RuntimeException e) {
            log.warn("Não deu para buscar as notícias de investimentos: {}", e.getMessage());
        }
    }

    /**
     * Notícias de cada FII, ação e ETF que alguém tem na carteira, uma vez por dia por código. Vai
     * aos poucos, para não sobrecarregar o site do veículo. O pedido leva só o código, nunca de quem é.
     */
    @Scheduled(initialDelayString = "PT2M", fixedDelayString = "PT15M")
    public void refreshTickers() {
        if (!properties.news().enabled()) return;
        Instant now = Instant.now();
        tickerChecks.values().removeIf(at -> at.plus(TICKER_EVERY).isBefore(now));
        investments.findTradedNames().stream()
                .flatMap(name -> Holdings.tickersIn(name.toUpperCase(Locale.ROOT)).stream()).distinct()
                .filter(ticker -> !tickerChecks.containsKey(ticker)).limit(TICKERS_PER_RUN)
                .forEach(ticker -> {
                    tickerChecks.put(ticker, now);
                    try {
                        service.save(client.ofTicker(ticker));
                    } catch (IOException | RuntimeException e) {
                        log.debug("Sem notícias de {}: {}", ticker, e.getMessage());
                    }
                });
    }

    /** Ao meio-dia. As 13h e 14h só alcançam quem ficou sem, por servidor fora do ar ou falta de notícia. */
    @Scheduled(cron = "${nummia.schedules.investment-news:0 0 12-14 * * *}", zone = "America/Sao_Paulo")
    public void sendDigest() {
        if (properties.news().enabled()) service.sendDigest(LocalDate.now(BRAZIL));
    }
}
