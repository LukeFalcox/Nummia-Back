package com.devfalco.nummia.security.ratelimit;

import com.devfalco.nummia.common.exception.TooManyRequestsException;
import com.devfalco.nummia.config.NummiaProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Limita, por IP, as requisições às rotas públicas de autenticação, que são o alvo de robôs
 * (força bruta de senha, criação de contas em massa, disparo de e-mails).
 *
 * <p>O IP vem de {@code request.getRemoteAddr()}. Atrás de proxy/CDN, o perfil {@code prod}
 * usa {@code server.forward-headers-strategy: framework} para que ele reflita o cliente real.
 */
@Slf4j
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 10) // antes do Turnstile: barra o excesso sem chamar a Cloudflare
public class AuthRateLimitFilter extends OncePerRequestFilter {

    private static final String MESSAGE = "Muitas requisições a partir da sua rede.";

    /** Rota → limite por IP. */
    private final Map<String, FixedWindowCounter> limits = Map.of(
            "/api/auth/login", new FixedWindowCounter(10, Duration.ofMinutes(1)),
            "/api/auth/login/2fa", new FixedWindowCounter(10, Duration.ofMinutes(1)),
            "/api/auth/reset-password", new FixedWindowCounter(10, Duration.ofMinutes(1)),
            "/api/auth/register", new FixedWindowCounter(10, Duration.ofHours(1)),
            "/api/auth/forgot-password", new FixedWindowCounter(5, Duration.ofMinutes(15)));

    private final boolean enabled;
    private final JsonMapper jsonMapper;

    public AuthRateLimitFilter(NummiaProperties properties, JsonMapper jsonMapper) {
        this.enabled = properties.authProtection().rateLimitEnabled();
        this.jsonMapper = jsonMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !enabled || !"POST".equals(request.getMethod()) || !limits.containsKey(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        String ip = request.getRemoteAddr();
        Optional<Duration> retryAfter = limits.get(path).hit(ip, Instant.now());
        if (retryAfter.isEmpty()) {
            chain.doFilter(request, response);
            return;
        }
        log.warn("Limite de requisições excedido: {} {}", ip, path);
        TooManyRequestsException ex = new TooManyRequestsException(
                TooManyRequestsException.waitMessage(MESSAGE, retryAfter.get()), retryAfter.get());
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage());
        pd.setTitle("Muitas tentativas");
        pd.setInstance(URI.create(path));
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(ex.retryAfterSeconds()));
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(jsonMapper.writeValueAsString(pd));
    }

    @Scheduled(fixedDelay = 10, timeUnit = TimeUnit.MINUTES)
    void purge() {
        Instant now = Instant.now();
        limits.values().forEach(counter -> counter.purge(now));
    }
}
