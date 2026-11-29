package com.devfalco.nummia.security.ratelimit;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Contador em memória por chave, em janelas fixas de tempo. Thread-safe.
 *
 * <p>Os dados ficam na memória da instância: reiniciar a API zera os contadores e, com várias
 * instâncias, cada uma conta separado. Para escalar horizontalmente, troque por um
 * armazenamento compartilhado (ex.: Redis).
 */
class FixedWindowCounter {

    private record Window(Instant start, int count) {
    }

    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final int limit;
    private final Duration window;

    FixedWindowCounter(int limit, Duration window) {
        this.limit = limit;
        this.window = window;
    }

    /**
     * Registra um evento para a chave. Se o limite da janela já foi passado, retorna quanto
     * falta para a janela reabrir.
     */
    Optional<Duration> hit(String key, Instant now) {
        Window current = windows.compute(key, (k, w) -> w == null || expired(w, now)
                ? new Window(now, 1)
                : new Window(w.start(), w.count() + 1));
        if (current.count() > limit) {
            return Optional.of(Duration.between(now, current.start().plus(window)));
        }
        return Optional.empty();
    }

    void reset(String key) {
        windows.remove(key);
    }

    /** Remove janelas vencidas, para a memória não crescer sem limite. */
    void purge(Instant now) {
        windows.values().removeIf(w -> expired(w, now));
    }

    private boolean expired(Window w, Instant now) {
        return !now.isBefore(w.start().plus(window));
    }
}
