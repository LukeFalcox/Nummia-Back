package com.devfalco.nummia.investment;

import com.devfalco.nummia.investment.StockQuoteClient.Quote;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Guarda as cotações na memória, para todos, e só consulta de novo quando o preço pode ter mudado. */
@Service
@RequiredArgsConstructor
public class StockQuoteService {

    private static final ZoneId BRAZIL = ZoneId.of("America/Sao_Paulo");
    private static final LocalTime OPEN = LocalTime.of(10, 0);
    /** O pregão acaba antes; a folga é o atraso da cotação. */
    private static final LocalTime CLOSE = LocalTime.of(19, 0);
    private static final Duration FRESH = Duration.ofMinutes(30);
    private static final Duration MAX_AGE = Duration.ofDays(7);

    private record Cached(Quote quote, Instant checkedAt) {
    }

    private final StockQuoteClient client;
    private final Map<String, Cached> quotes = new ConcurrentHashMap<>();

    /** Se a consulta falhar, vale a última cotação conhecida, com a data dela. */
    public Optional<Quote> quote(String ticker) {
        if (!client.enabled()) return Optional.empty();
        Instant now = Instant.now();
        if (stale(quotes.get(ticker), now)) fetch(ticker, now);
        Quote quote = quotes.get(ticker).quote();
        return Optional.ofNullable(quote).filter(q -> q.at().isAfter(now.minus(MAX_AGE)));
    }

    /** Um pedido por vez: é o limite do plano grátis. */
    private synchronized void fetch(String ticker, Instant now) {
        Cached old = quotes.get(ticker);
        if (!stale(old, now)) return;
        Quote found = client.quote(ticker).orElse(old == null ? null : old.quote());
        quotes.put(ticker, new Cached(found, now));
    }

    private static boolean stale(Cached cached, Instant now) {
        if (cached == null) return true;
        Instant limit = cached.quote() == null ? now.minus(FRESH) : staleBefore(now.atZone(BRAZIL));
        return cached.checkedAt().isBefore(limit);
    }

    /** Com a bolsa fechada, basta ter consultado depois do último fechamento. */
    static Instant staleBefore(ZonedDateTime now) {
        LocalTime time = now.toLocalTime();
        if (tradingDay(now) && !time.isBefore(OPEN) && time.isBefore(CLOSE)) return now.toInstant().minus(FRESH);
        ZonedDateTime close = now.with(CLOSE);
        if (close.isAfter(now)) close = close.minusDays(1);
        while (!tradingDay(close)) close = close.minusDays(1);
        return close.toInstant();
    }

    private static boolean tradingDay(ZonedDateTime day) {
        return day.getDayOfWeek() != DayOfWeek.SATURDAY && day.getDayOfWeek() != DayOfWeek.SUNDAY;
    }
}
