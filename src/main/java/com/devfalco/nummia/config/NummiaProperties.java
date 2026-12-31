package com.devfalco.nummia.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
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
        @Valid @NotNull Billing billing,
        @Valid @NotNull OpenFinance openFinance,
        @Valid @NotNull Whatsapp whatsapp,
        @Valid @NotNull News news,
        @Valid @NotNull Youtube youtube,
        @Valid @NotNull Crypto crypto,
        @Valid @NotNull Fundamentals fundamentals,
        @Valid @NotNull Quotes quotes
) {

    /**
     * Cotação das criptomoedas em reais, dos dados públicos do Mercado Bitcoin (sem chave e sem custo).
     *
     * @param enabled atualiza os saldos sozinho; desligado, o saldo é o que a pessoa digitou
     */
    public record Crypto(boolean enabled, @NotBlank String baseUrl) {
    }

    /**
     * Dados públicos de FIIs e empresas, dos arquivos abertos da CVM (grátis, sem chave).
     *
     * @param enabled busca os arquivos uma vez por semana; desligado, a tela mostra o que já tem
     */
    public record Fundamentals(boolean enabled, @NotBlank String cvmUrl) {
    }

    /**
     * Cotação de ações, FIIs e ETFs na brapi (plano grátis). Sem o token, a tela do ativo usa o preço
     * da carteira.
     */
    public record Quotes(@NotNull String token, @NotBlank String baseUrl) {
    }

    /**
     * Notícias de investimentos, dos feeds RSS dos veículos.
     *
     * @param enabled busca as notícias e envia o aviso diário; desligado, a aba mostra o que já tem
     * @param feeds   endereços dos feeds; o veículo precisa estar em NewsOutlet
     * @param tickerFeed feed de um código de negociação, com {ticker} no lugar do código
     */
    public record News(boolean enabled, @NotEmpty List<@NotBlank String> feeds, @NotBlank String tickerFeed) {
    }

    /**
     * Últimos vídeos dos canais de investimento (YouTube Data API v3, grátis). Sem a chave, a parte
     * de vídeos não aparece no app.
     */
    public record Youtube(@NotNull String apiKey, @NotBlank String baseUrl) {
    }

    /**
     * Lançar gastos pelo WhatsApp (Cloud API da Meta). Sem as credenciais, o recurso fica desligado:
     * o webhook recusa tudo e o card não aparece em Configurações.
     *
     * @param number                   número do Nummia com DDI, só dígitos (link wa.me)
     * @param phoneNumberId            id do número na Meta
     * @param accessToken              token permanente (usuário do sistema)
     * @param appSecret                chave secreta do app, que assina o webhook
     * @param verifyToken              token escolhido por nós ao cadastrar o webhook
     * @param baseUrl                  Graph API com a versão
     * @param maxRepliesPerMonth       teto de respostas por mês, somando todo mundo: a Meta dá 1.000
     *                                 grátis por número. Passou do teto, o gasto entra sem resposta
     * @param maxRepliesPerUserPerMonth teto por pessoa, para uma só não gastar a cota de todas
     */
    public record Whatsapp(String number, String phoneNumberId, String accessToken, String appSecret,
                           String verifyToken, @NotBlank String baseUrl,
                           @Min(0) int maxRepliesPerMonth, @Min(0) int maxRepliesPerUserPerMonth) {
        public boolean enabled() {
            return java.util.stream.Stream.of(number, phoneNumberId, accessToken, appSecret, verifyToken)
                    .noneMatch(v -> v == null || v.isBlank());
        }
    }

    /**
     * Open Finance pela Pluggy (aba de investimentos). Sem {@code clientId}/{@code clientSecret},
     * a conexão com bancos fica desativada e a aba aceita só investimentos lançados à mão.
     *
     * @param personalEmail  conta que conecta os próprios dados pelo MeuPluggy (grátis, uso pessoal),
     *                       colando o código da conexão. Só ela vê o Open Finance
     * @param openToAll      libera o widget da Pluggy para todos os usuários (exige o plano pago dela)
     * @param baseUrl        API da Pluggy (https://api.pluggy.ai)
     * @param includeSandbox mostra as instituições de teste da Pluggy no widget (só para testes)
     */
    public record OpenFinance(String clientId, String clientSecret, @NotBlank String baseUrl,
                              boolean includeSandbox, String personalEmail, boolean openToAll) {
        public boolean enabled() {
            return clientId != null && !clientId.isBlank() && clientSecret != null && !clientSecret.isBlank();
        }

        public boolean isPersonal(String email) {
            return personalEmail != null && !personalEmail.isBlank() && email != null
                    && personalEmail.trim().equalsIgnoreCase(email.trim());
        }
    }

    /**
     * Planos e cobrança.
     *
     * @param monthlyPrice              preço do Premium mensal (R$)
     * @param yearlyPrice               preço do Premium anual (R$)
     * @param freeMaxAccounts           contas ativas no plano Grátis
     * @param freeMaxGoals              metas ativas no plano Grátis
     * @param freeMaxAssistantQuestions perguntas ao assistente por mês no plano Grátis
     * @param freeMaxImports            importações de extrato por mês no plano Grátis
     * @param freeMaxHouseholdPeople    pessoas na conta família do plano Grátis, contando o dono (0 ou 1 = só Premium)
     * @param freeMaxOpenFinanceConnections conexões do Open Finance no plano Grátis (0 = só Premium)
     * @param premiumTrialDays          dias de Premium grátis no cadastro, sem cartão (0 = sem teste)
     */
    public record Billing(@Valid @NotNull Asaas asaas,
                          @NotNull java.math.BigDecimal monthlyPrice,
                          @NotNull java.math.BigDecimal yearlyPrice,
                          @Min(0) int freeMaxAccounts,
                          @Min(0) int freeMaxGoals,
                          @Min(0) int freeMaxAssistantQuestions,
                          @Min(0) int freeMaxImports,
                          @Min(0) int freeMaxHouseholdPeople,
                          @Min(0) int freeMaxOpenFinanceConnections,
                          @Min(0) int premiumTrialDays) {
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
     *
     * @param replyTo    para onde vão as respostas (vazio = para o remetente)
     * @param onboarding boas-vindas e lembrete do primeiro gasto
     * @param monthlyReport resumo do mês anterior, no dia 1º
     * @param b3ImportReminder lembrete mensal para importar de novo a planilha da B3
     */
    public record Mail(@NotBlank String from, String replyTo, boolean logLinks,
                       @Valid @NotNull Onboarding onboarding,
                       @Valid @NotNull MonthlyReport monthlyReport,
                       @Valid @NotNull B3ImportReminder b3ImportReminder) {
    }

    /** Resumo mensal por e-mail; desligado, nada é enviado. */
    public record MonthlyReport(boolean enabled) {
    }

    /** Lembrete da B3 por e-mail; desligado, fica só o aviso dentro do app. */
    public record B3ImportReminder(boolean enabled) {
    }

    /**
     * E-mails para quem acabou de se cadastrar.
     *
     * @param enabled        liga os dois e-mails; desligado, nada é enviado
     * @param reminderAfter  tempo desde o cadastro até o lembrete de quem não lançou nada
     * @param reminderMaxAge cadastros mais antigos que isso não recebem o lembrete
     */
    public record Onboarding(boolean enabled, @NotNull Duration reminderAfter, @NotNull Duration reminderMaxAge) {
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
     * Serviço externo de IA (n8n, LangGraph, serviço Python...). Quando {@code webhookUrl}
     * estiver vazio, o assistente usa respostas locais baseadas em regras.
     */
    public record Ai(String webhookUrl, String apiKey, Duration timeout, int historySize) {
        public Ai {
            timeout = timeout == null ? Duration.ofSeconds(30) : timeout;
            historySize = historySize <= 0 ? 10 : historySize;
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
