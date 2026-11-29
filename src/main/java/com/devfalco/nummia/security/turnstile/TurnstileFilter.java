package com.devfalco.nummia.security.turnstile;

import com.devfalco.nummia.config.NummiaProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * Exige um token válido do Cloudflare Turnstile (cabeçalho {@value #HEADER}) nas rotas públicas
 * mais visadas por robôs: login, cadastro e "esqueci minha senha".
 *
 * <p>Só fica ativo quando {@code nummia.turnstile.secret-key} está definido. Se a Cloudflare
 * estiver fora do ar, a requisição passa (o limite de tentativas continua valendo), para que
 * uma falha externa não impeça os usuários de entrar.
 */
@Slf4j
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 5)
public class TurnstileFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Turnstile-Token";
    static final String MESSAGE =
            "Não foi possível confirmar que você não é um robô. Recarregue a página e tente novamente.";

    private static final Set<String> PROTECTED_PATHS =
            Set.of("/api/auth/login", "/api/auth/register", "/api/auth/forgot-password");

    private final boolean enabled;
    private final TurnstileClient client;
    private final JsonMapper jsonMapper;

    public TurnstileFilter(NummiaProperties properties, TurnstileClient client, JsonMapper jsonMapper) {
        this.enabled = properties.turnstile().enabled();
        this.client = client;
        this.jsonMapper = jsonMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !enabled || !"POST".equals(request.getMethod()) || !PROTECTED_PATHS.contains(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String token = request.getHeader(HEADER);
        TurnstileClient.Result result = token == null || token.isBlank() || token.length() > 2048
                ? TurnstileClient.Result.INVALID
                : client.verify(token, request.getRemoteAddr());

        if (result == TurnstileClient.Result.INVALID) {
            reject(request, response);
            return;
        }
        if (result == TurnstileClient.Result.UNAVAILABLE) {
            log.warn("Turnstile indisponível; liberando {} sem verificação.", request.getRequestURI());
        }
        chain.doFilter(request, response);
    }

    private void reject(HttpServletRequest request, HttpServletResponse response) throws IOException {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, MESSAGE);
        pd.setTitle("Verificação anti-robô falhou");
        pd.setInstance(URI.create(request.getRequestURI()));
        pd.setProperty("code", "CAPTCHA_FAILED");
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(jsonMapper.writeValueAsString(pd));
    }
}
