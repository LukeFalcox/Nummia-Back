package com.devfalco.nummia.investment;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Saldo em reais das criptomoedas lançadas com código e quantidade. */
@Slf4j
@Service
@RequiredArgsConstructor
public class CryptoPriceService {

    private static final Pattern SYMBOL = Pattern.compile("[A-Z0-9]{2,10}");
    private static final Duration FRESH = Duration.ofMinutes(5);

    private record Quote(BigDecimal price, Instant at) {
    }

    private final CryptoPriceClient client;
    private final InvestmentRepository investments;
    private final Map<String, Quote> quotes = new ConcurrentHashMap<>();

    /** Quantidade vezes a cotação, ou null se não é o caso ou não há cotação. */
    public BigDecimal value(Investment i) {
        if (i.getType() != InvestmentType.CRYPTO || i.getCode() == null || i.getQuantity() == null) return null;
        String symbol = symbol(i);
        if (!SYMBOL.matcher(symbol).matches()) return null;
        Quote quote = quotes.get(symbol);
        if (quote == null || quote.at().isBefore(Instant.now().minus(FRESH))) {
            quote = client.priceInReais(symbol).map(p -> new Quote(p, Instant.now())).orElse(null);
            if (quote == null) return null;
            quotes.put(symbol, quote);
        }
        return i.getQuantity().multiply(quote.price()).setScale(2, RoundingMode.HALF_UP);
    }

    /** Sem cotação, fica o último saldo conhecido. */
    @Scheduled(cron = "${nummia.schedules.crypto-prices:0 40 1,7,13,19 * * *}", zone = "America/Sao_Paulo")
    public void refresh() {
        Map<String, List<Investment>> bySymbol = investments.findQuotedCrypto().stream()
                .collect(Collectors.groupingBy(CryptoPriceService::symbol));
        boolean first = true;
        for (List<Investment> same : bySymbol.values()) {
            if (!first && !pause()) return;
            first = false;
            for (Investment i : same) {
                BigDecimal value = value(i);
                if (value == null) break;
                investments.updateBalance(i.getId(), i.getQuantity(), value);
            }
        }
    }

    /** O Mercado Bitcoin aceita um pedido por segundo. */
    private static boolean pause() {
        try {
            Thread.sleep(1100);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static String symbol(Investment i) {
        return i.getCode().trim().toUpperCase(Locale.ROOT);
    }
}
