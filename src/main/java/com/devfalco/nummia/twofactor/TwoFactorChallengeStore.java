package com.devfalco.nummia.twofactor;

import com.devfalco.nummia.config.NummiaProperties;
import com.devfalco.nummia.security.TokenHasher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Desafios de login em duas etapas: depois de acertar a senha, o usuário recebe um token
 * opaco de curta duração e precisa enviá-lo junto com o código do app autenticador.
 *
 * <p>Fica em memória (como os contadores de tentativas): reiniciar a API invalida os
 * desafios em andamento, e o usuário só precisa informar a senha de novo.
 */
@Component
public class TwoFactorChallengeStore {

    /** Códigos errados permitidos por desafio; depois disso, é preciso digitar a senha de novo. */
    static final int MAX_ATTEMPTS = 5;

    public record Challenge(UUID userId, String email, Instant expiresAt, int attempts) {
    }

    private final Map<String, Challenge> challenges = new ConcurrentHashMap<>();
    private final Duration ttl;

    public TwoFactorChallengeStore(NummiaProperties properties) {
        this.ttl = properties.twoFactor().challengeTtl();
    }

    public Duration ttl() {
        return ttl;
    }

    /** Cria um desafio e devolve o token (só o hash fica guardado). */
    public String create(UUID userId, String email) {
        String raw = TokenHasher.newToken();
        challenges.put(TokenHasher.sha256(raw), new Challenge(userId, email, Instant.now().plus(ttl), 0));
        return raw;
    }

    public Optional<Challenge> find(String rawToken) {
        Challenge c = challenges.get(TokenHasher.sha256(rawToken));
        if (c == null || !Instant.now().isBefore(c.expiresAt())) {
            return Optional.empty();
        }
        return Optional.of(c);
    }

    /** Registra um código errado; remove o desafio ao atingir o limite. */
    public void recordFailure(String rawToken) {
        challenges.computeIfPresent(TokenHasher.sha256(rawToken), (k, c) ->
                c.attempts() + 1 >= MAX_ATTEMPTS ? null
                        : new Challenge(c.userId(), c.email(), c.expiresAt(), c.attempts() + 1));
    }

    public void remove(String rawToken) {
        challenges.remove(TokenHasher.sha256(rawToken));
    }

    @Scheduled(fixedDelay = 10, timeUnit = TimeUnit.MINUTES)
    void purge() {
        Instant now = Instant.now();
        challenges.values().removeIf(c -> !now.isBefore(c.expiresAt()));
    }
}
