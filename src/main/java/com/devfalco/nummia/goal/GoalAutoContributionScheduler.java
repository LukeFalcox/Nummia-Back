package com.devfalco.nummia.goal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.UUID;

/** Faz os aportes automáticos vencidos das metas (algumas vezes ao dia e ao subir a API). */
@Slf4j
@Component
@RequiredArgsConstructor
public class GoalAutoContributionScheduler {

    private final GoalRepository repository;
    private final GoalService service;

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        run();
    }

    @Scheduled(cron = "${nummia.schedules.goal-auto-contributions:0 10 0,6,12,18 * * *}")
    public void run() {
        LocalDate today = LocalDate.now();
        int total = 0;
        for (UUID id : repository.findDueAutoContributionIds(today)) {
            try {
                total += service.runAutoContributions(id, today);
            } catch (RuntimeException e) {
                log.warn("Falha no aporte automático da meta {}: {}", id, e.getMessage());
            }
        }
        if (total > 0) {
            log.info("{} aporte(s) automático(s) feito(s)", total);
        }
    }
}
