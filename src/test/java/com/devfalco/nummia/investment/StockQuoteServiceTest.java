package com.devfalco.nummia.investment;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.ZonedDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class StockQuoteServiceTest {

    private static Instant staleBefore(String local) {
        return StockQuoteService.staleBefore(ZonedDateTime.parse(local + "-03:00[America/Sao_Paulo]"));
    }

    @Test
    void onlyAsksAgainWhenThePriceMayHaveChanged() {
        // Quarta às 11h: vale por 30 minutos.
        assertThat(staleBefore("2026-12-30T11:00:00")).isEqualTo(Instant.parse("2026-12-30T13:30:00Z"));
        // Depois do pregão, vale o fechamento do dia; antes dele, o da véspera.
        assertThat(staleBefore("2026-12-30T21:00:00")).isEqualTo(Instant.parse("2026-12-30T22:00:00Z"));
        assertThat(staleBefore("2026-12-30T08:00:00")).isEqualTo(Instant.parse("2026-12-29T22:00:00Z"));
        // Domingo e segunda cedo: o de sexta.
        assertThat(staleBefore("2026-12-27T15:00:00")).isEqualTo(Instant.parse("2026-12-25T22:00:00Z"));
        assertThat(staleBefore("2026-12-28T09:00:00")).isEqualTo(Instant.parse("2026-12-25T22:00:00Z"));
    }
}
