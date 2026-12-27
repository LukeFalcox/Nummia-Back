package com.devfalco.nummia.investment.news;

import com.devfalco.nummia.config.NummiaProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

@Slf4j
@Component
@RequiredArgsConstructor
public class InvestmentNewsScheduler {

    private static final ZoneId BRAZIL = ZoneId.of("America/Sao_Paulo");
    static final Duration REFRESH_EVERY = Duration.ofHours(1);

    private final NewsFeedClient client;
    private final InvestmentNewsService service;
    private final NummiaProperties properties;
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

    /** Ao meio-dia. As 13h e 14h só alcançam quem ficou sem, por servidor fora do ar ou falta de notícia. */
    @Scheduled(cron = "${nummia.schedules.investment-news:0 0 12-14 * * *}", zone = "America/Sao_Paulo")
    public void sendDigest() {
        if (properties.news().enabled()) service.sendDigest(LocalDate.now(BRAZIL));
    }
}
