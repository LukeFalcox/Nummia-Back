package com.devfalco.nummia.security.ratelimit;

import com.devfalco.nummia.common.exception.TooManyRequestsException;
import com.devfalco.nummia.config.NummiaProperties;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bloqueio temporário de login por e-mail depois de várias senhas erradas seguidas.
 *
 * <p>Conta tentativas para qualquer e-mail, cadastrado ou não, para que o bloqueio não revele
 * quais e-mails têm conta. Os contadores ficam em memória (ver {@link FixedWindowCounter}).
 */
@Service
public class LoginAttemptService {

    private record State(int failures, Instant firstFailure, Instant lockedUntil) {
    }

    private final Map<String, State> states = new ConcurrentHashMap<>();
    private final int maxFailures;
    private final Duration lockDuration;

    public LoginAttemptService(NummiaProperties properties) {
        this.maxFailures = properties.authProtection().maxFailedLogins();
        this.lockDuration = properties.authProtection().lockDuration();
    }

    /** Lança 429 se o e-mail estiver bloqueado, mesmo que a senha informada agora esteja certa. */
    public void checkNotLocked(String email) {
        State state = states.get(key(email));
        Instant now = Instant.now();
        if (state != null && state.lockedUntil() != null && now.isBefore(state.lockedUntil())) {
            throw new TooManyRequestsException(
                    TooManyRequestsException.waitMessage("Muitas tentativas de login sem sucesso.",
                            Duration.between(now, state.lockedUntil())),
                    Duration.between(now, state.lockedUntil()));
        }
    }

    /** Registra uma senha errada; ao atingir o limite, bloqueia o e-mail por {@code lockDuration}. */
    public void recordFailure(String email) {
        Instant now = Instant.now();
        states.compute(key(email), (k, s) -> {
            boolean fresh = s == null
                    || (s.lockedUntil() != null && !now.isBefore(s.lockedUntil()))
                    || (s.lockedUntil() == null && !now.isBefore(s.firstFailure().plus(lockDuration)));
            int failures = fresh ? 1 : s.failures() + 1;
            Instant first = fresh ? now : s.firstFailure();
            Instant lockedUntil = failures >= maxFailures ? now.plus(lockDuration) : null;
            return new State(failures, first, lockedUntil);
        });
    }

    /** Login certo ou senha redefinida: zera o contador do e-mail. */
    public void reset(String email) {
        states.remove(key(email));
    }

    @Scheduled(fixedDelay = 10, timeUnit = java.util.concurrent.TimeUnit.MINUTES)
    void purge() {
        Instant now = Instant.now();
        states.values().removeIf(s -> s.lockedUntil() != null
                ? !now.isBefore(s.lockedUntil())
                : !now.isBefore(s.firstFailure().plus(lockDuration)));
    }

    private static String key(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
