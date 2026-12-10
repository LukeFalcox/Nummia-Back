package com.devfalco.nummia.transaction;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.UUID;

/** Roda todo dia (e ao subir a API, caso ela tenha ficado parada) os lançamentos recorrentes vencidos. */
@Slf4j
@Component
@RequiredArgsConstructor
public class RecurringTransactionScheduler {

    private final TransactionRepository repository;
    private final RecurringTransactionService service;

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        run();
    }

    @Scheduled(cron = "${nummia.schedules.recurring-transactions:0 5 0,6,12,18 * * *}")
    public void run() {
        LocalDate today = LocalDate.now();
        int total = 0;
        for (UUID id : repository.findDueRecurringIds(today)) {
            try {
                total += service.generate(id, today);
            } catch (RuntimeException e) {
                log.warn("Falha ao lançar a recorrente {}: {}", id, e.getMessage());
            }
        }
        if (total > 0) {
            log.info("{} lançamento(s) recorrente(s) criado(s)", total);
        }
    }
}
