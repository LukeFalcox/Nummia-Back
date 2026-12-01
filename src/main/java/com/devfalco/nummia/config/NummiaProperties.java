package com.devfalco.nummia.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.List;

/**
 * Configurações específicas da NUMMIA ({@code nummia.*}).
 * Segredos devem ser informados via variáveis de ambiente, nunca versionados.
 */
@Validated
@ConfigurationProperties(prefix = "nummia")
public record NummiaProperties(
        @Valid @NotNull Jwt jwt,
        @Valid @NotNull Cors cors,
        @Valid @NotNull Ai ai,
        @Valid @NotNull Automation automation,
        @NotBlank String frontendUrl,
        @Valid @NotNull Mail mail,
        @Valid @NotNull PasswordReset passwordReset,
        @Valid @NotNull AuthProtection authProtection,
        @Valid @NotNull Turnstile turnstile,
        @Valid @NotNull TwoFactor twoFactor,
        @Valid @NotNull Billing billing
) {

    /**
     * Planos e cobrança.
     *
     * @param monthlyPrice              preço do Premium mensal (R$)
     * @param yearlyPrice               preço do Premium anual (R$)
     * @param freeMaxAccounts           contas ativas no plano Grátis
     * @param freeMaxGoals              metas ativas no plano Grátis
     * @param freeMaxAssistantQuestions perguntas ao assistente por mês no plano Grátis
     */
    public record Billing(@Valid @NotNull Asaas asaas,
                          @NotNull java.math.BigDecimal monthlyPrice,
                          @NotNull java.math.BigDecimal yearlyPrice,
                          @Min(0) int freeMaxAccounts,
                          @Min(0) int freeMaxGoals,
                          @Min(0) int freeMaxAssistantQuestions) {
    }

    /**
     * Asaas (gateway de pagamento). Sem {@code apiKey}, a cobrança fica desativada.
     *
     * @param baseUrl      sandbox: https://api-sandbox.asaas.com/v3 — produção: https://api.asaas.com/v3
     * @param webhookToken token configurado no webhook do Asaas (cabeçalho asaas-access-token)
     */
    public record Asaas(String apiKey, @NotBlank String baseUrl, String webhookToken) {
        public boolean enabled() {
            return apiKey != null && !apiKey.isBlank();
        }
    }

    /**
     * Verificação em duas etapas (TOTP).
     *
     * @param encryptionKey chave para criptografar os segredos TOTP no banco (vazia = derivada do JWT)
     * @param issuer        nome mostrado no app autenticador
     * @param challengeTtl  tempo para digitar o código depois de acertar a senha
     */
    public record TwoFactor(String encryptionKey, @NotBlank String issuer, @NotNull Duration challengeTtl) {
    }

    /**
     * Cloudflare Turnstile (anti-robô) em login, cadastro e "esqueci minha senha".
     * Vazio = desativado. A site key correspondente vai no front (VITE_TURNSTILE_SITE_KEY).
     */
    public record Turnstile(String secretKey) {
        public boolean enabled() {
            return secretKey != null && !secretKey.isBlank();
        }
    }

    /**
     * Proteção contra força bruta nas rotas de autenticação.
     *
     * @param rateLimitEnabled limita requisições por IP em login, cadastro e redefinição de senha
     * @param maxFailedLogins  senhas erradas seguidas que bloqueiam o e-mail
     * @param lockDuration     tempo de bloqueio (e janela em que as falhas são contadas)
     */
    public record AuthProtection(boolean rateLimitEnabled,
                                 @Min(1) int maxFailedLogins,
                                 @NotNull Duration lockDuration) {
    }

    public NummiaProperties {
        frontendUrl = frontendUrl == null ? null : frontendUrl.replaceAll("/+$", "");
    }

    /**
     * E-mails transacionais. O envio usa SMTP quando {@code spring.mail.host} está definido
     * (variável SPRING_MAIL_HOST). Sem SMTP, nada é enviado; com {@code logLinks}, o conteúdo
     * vai para o log — útil só em desenvolvimento, pois expõe os links de redefinição.
     */
    public record Mail(@NotBlank String from, boolean logLinks) {
    }

    public record PasswordReset(@NotNull Duration tokenTtl, @NotNull Duration resendInterval) {
    }

    public record Jwt(
            @NotBlank @Size(min = 32, message = "nummia.jwt.secret deve ter no mínimo 32 caracteres") String secret,
            @NotBlank String issuer,
            @NotNull Duration accessTokenTtl,
            @NotNull Duration refreshTokenTtl
    ) {
    }

    public record Cors(List<String> allowedOrigins) {
        public Cors {
            allowedOrigins = allowedOrigins == null ? List.of() : allowedOrigins;
        }
    }

    /**
     * Provedor de IA do assistente. Com {@code anthropicApiKey} preenchida, usa o Claude;
     * senão, o serviço externo em {@code webhookUrl} (n8n, LangGraph...); sem nenhum dos dois,
     * respostas locais baseadas em regras.
     */
    public record Ai(String anthropicApiKey, String model, String webhookUrl, String apiKey, Duration timeout,
                     int historySize) {
        public Ai {
            model = model == null || model.isBlank() ? "claude-haiku-5-5" : model;
            timeout = timeout == null ? Duration.ofSeconds(30) : timeout;
            historySize = historySize <= 0 ? 10 : historySize;
        }

        public boolean claudeEnabled() {
            return anthropicApiKey != null && !anthropicApiKey.isBlank();
        }

        public boolean enabled() {
            return webhookUrl != null && !webhookUrl.isBlank();
        }
    }

    /** Webhook (ex.: n8n) que recebe eventos da plataforma, como notificações geradas. */
    public record Automation(String webhookUrl, String secret) {
        public boolean enabled() {
            return webhookUrl != null && !webhookUrl.isBlank();
        }
    }
}
