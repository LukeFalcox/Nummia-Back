package com.devfalco.nummia.investment;

import com.devfalco.nummia.investment.pluggy.PluggyClient;
import com.devfalco.nummia.transaction.importer.BankFeedService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Atualiza os investimentos e os extratos de todas as conexões do Open Finance. Roda três vezes por
 * dia porque o MeuPluggy busca os dados no banco uma vez, sem hora certa.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OpenFinanceSyncScheduler {

    private final OpenFinanceConnectionRepository connections;
    private final OpenFinanceService service;
    private final PluggyClient pluggy;
    private final BankFeedService feeds;

    @Scheduled(cron = "${nummia.schedules.open-finance-sync:0 30 7,13,20 * * *}", zone = "America/Sao_Paulo")
    public void run() {
        if (!pluggy.enabled()) return;
        int ok = 0;
        for (UUID id : connections.findAllIds()) {
            try {
                service.sync(id);
                feeds.syncConnection(id);
                ok++;
            } catch (RuntimeException e) {
                log.warn("Falha ao atualizar a conexão do Open Finance {}: {}", id, e.getMessage());
            }
        }
        if (ok > 0) log.info("{} conexão(ões) do Open Finance atualizada(s)", ok);
    }
}
