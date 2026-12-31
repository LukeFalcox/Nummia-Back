package com.devfalco.nummia.investment.fundamentals;

import com.devfalco.nummia.config.NummiaProperties;
import com.devfalco.nummia.investment.fundamentals.AssetFundamentals.Kind;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** A CVM atualiza os arquivos toda semana. A data da última busca fica no banco: reiniciar não repete. */
@Slf4j
@Component
@RequiredArgsConstructor
public class FundamentalsScheduler {

    private static final ZoneId BRAZIL = ZoneId.of("America/Sao_Paulo");
    private static final Duration REFRESH_EVERY = Duration.ofDays(7);

    private interface Refresh {
        int run(int year) throws IOException;
    }

    private final FundamentalsService service;
    private final AssetFundamentalsRepository repository;
    private final NummiaProperties properties;

    /** Confere a cada 6 horas; se a CVM falhar, é também o intervalo até tentar de novo. */
    @Scheduled(initialDelayString = "PT3M", fixedDelayString = "PT6H")
    public void refresh() {
        if (!properties.fundamentals().enabled()) return;
        refresh(Kind.FUND, service::refreshFunds);
        refresh(Kind.COMPANY, service::refreshCompanies);
    }

    private void refresh(Kind kind, Refresh refresh) {
        Instant last = repository.lastCheck(kind);
        if (last != null && last.plus(REFRESH_EVERY).isAfter(Instant.now())) return;
        try {
            Instant start = Instant.now();
            int found = refresh.run(LocalDate.now(BRAZIL).getYear());
            log.info("Dados da CVM ({}): {} códigos em {} s", kind, found,
                    Duration.between(start, Instant.now()).toSeconds());
        } catch (IOException | RuntimeException e) {
            log.warn("Não deu para atualizar os dados da CVM ({}): {}", kind, e.getMessage());
        }
    }
}
