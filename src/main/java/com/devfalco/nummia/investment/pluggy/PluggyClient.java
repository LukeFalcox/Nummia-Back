package com.devfalco.nummia.investment.pluggy;

import com.devfalco.nummia.common.exception.BusinessException;
import com.devfalco.nummia.config.NummiaProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriUtils;

import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Cliente da API da Pluggy (agregador de Open Finance): autenticação, connect token do widget,
 * itens (conexões), investimentos, contas e lançamentos.
 *
 * @see <a href="https://docs.pluggy.ai">Documentação da Pluggy</a>
 */
@Slf4j
@Component
public class PluggyClient {

    /** A API key da Pluggy vale 2 horas; renova um pouco antes. */
    private static final Duration API_KEY_TTL = Duration.ofMinutes(110);
    private static final String UNAVAILABLE = "Não foi possível falar com o Open Finance agora. Tente novamente.";

    public record Connector(Integer id, String name, String imageUrl, String primaryColor) {
    }

    public record ItemError(String code, String message) {
    }

    /** Item = consentimento do usuário numa instituição. */
    public record Item(String id, Connector connector, String status, String executionStatus,
                       String clientUserId, ItemError error) {
    }

    public record Institution(String name, String number) {
    }

    public record Investment(String id, String name, String code, String type, String subtype,
                             BigDecimal balance, BigDecimal amount, BigDecimal amountOriginal,
                             BigDecimal quantity, BigDecimal annualRate, BigDecimal fixedAnnualRate,
                             BigDecimal rate, String rateType, String dueDate, String status,
                             String issuer, Institution institution) {
    }

    /** Conta corrente, conta da corretora (BANK) ou cartão (CREDIT). No cartão, balance é o limite usado. */
    public record Account(String id, String type, String subtype, String name, String marketingName,
                          String number, BigDecimal balance, String currencyCode, CreditData creditData) {
    }

    public record CreditData(String balanceCloseDate, String balanceDueDate, BigDecimal creditLimit,
                             BigDecimal availableCreditLimit) {
    }

    /**
     * @param amount     o sinal muda entre conta e cartão; o sentido é dado por {@code type}
     * @param date       instante em UTC
     * @param type       DEBIT = saiu dinheiro (ou compra no cartão); CREDIT = entrou
     * @param status     POSTED ou PENDING (fatura aberta, agendamento)
     * @param categoryId categoria da Pluggy; pode não vir, conforme o plano
     */
    public record Transaction(String id, String description, BigDecimal amount, BigDecimal amountInAccountCurrency,
                              String currencyCode, String date, String type, String status, String categoryId,
                              PaymentData paymentData) {
    }

    public record PaymentData(Party payer, Party receiver) {
    }

    public record Party(String name, Document documentNumber) {
    }

    /** @param type CPF ou CNPJ */
    public record Document(String type, String value) {
    }

    record AccountPage(List<Account> results) {
    }

    record TransactionPage(List<Transaction> results, String next) {
    }

    record AuthResponse(String apiKey) {
    }

    record ConnectTokenResponse(String accessToken) {
    }

    record InvestmentPage(List<Investment> results, Integer totalPages, Integer page) {
    }

    private final NummiaProperties.OpenFinance config;
    private final RestClient restClient;
    private String apiKey;
    private Instant apiKeyExpiresAt = Instant.EPOCH;

    public PluggyClient(NummiaProperties properties, RestClient.Builder builder) {
        this.config = properties.openFinance();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(30));
        this.restClient = builder.baseUrl(config.baseUrl()).requestFactory(factory)
                .defaultHeader("User-Agent", "Nummia").build();
    }

    public boolean enabled() {
        return config.enabled();
    }

    public boolean includeSandbox() {
        return config.includeSandbox();
    }

    /**
     * Token de 30 minutos para abrir o widget Pluggy Connect no navegador.
     *
     * @param clientUserId dono dos dados no Nummia (volta no item, para conferir a quem pertence)
     * @param itemId       item a reconectar/atualizar, ou null para uma conexão nova
     */
    public String createConnectToken(String clientUserId, String itemId) {
        Map<String, Object> body = new HashMap<>();
        body.put("options", Map.of("clientUserId", clientUserId, "avoidDuplicates", true));
        if (itemId != null) body.put("itemId", itemId);
        return call(c -> c.post().uri("/connect_token").contentType(MediaType.APPLICATION_JSON).body(body)
                .retrieve().body(ConnectTokenResponse.class)).accessToken();
    }

    public Item getItem(String itemId) {
        return call(c -> c.get().uri("/items/{id}", itemId).retrieve().body(Item.class));
    }

    public void deleteItem(String itemId) {
        try {
            call(c -> c.delete().uri("/items/{id}", itemId).retrieve().toBodilessEntity());
        } catch (BusinessException e) {
            // Já apagado na Pluggy (ou fora do ar): os dados locais são apagados mesmo assim.
            log.warn("Não foi possível apagar o item {} na Pluggy: {}", itemId, e.getMessage());
        }
    }

    public List<Investment> listInvestments(String itemId) {
        List<Investment> all = new ArrayList<>();
        int page = 1;
        while (true) {
            int current = page;
            InvestmentPage result = call(c -> c.get()
                    .uri("/investments?itemId={id}&pageSize=500&page={page}", itemId, current)
                    .retrieve().body(InvestmentPage.class));
            if (result == null || result.results() == null) break;
            all.addAll(result.results());
            if (result.totalPages() == null || page >= result.totalPages() || page >= 20) break;
            page++;
        }
        return all;
    }

    public List<Account> listAccounts(String itemId) {
        AccountPage page = call(c -> c.get().uri("/accounts?itemId={id}", itemId).retrieve().body(AccountPage.class));
        return page == null || page.results() == null ? List.of() : page.results();
    }

    /** Lançamentos de uma conta a partir da data. A Pluggy guarda até 12 meses. */
    public List<Transaction> listTransactions(String accountId, LocalDate from) {
        List<Transaction> all = new ArrayList<>();
        String query = "?accountId=" + UriUtils.encode(accountId, StandardCharsets.UTF_8) + "&dateFrom=" + from;
        for (int page = 0; page < 50 && query != null; page++) {
            // "next" já vem pronto e codificado: só a parte da consulta é usada, sempre no mesmo endereço.
            URI uri = URI.create(config.baseUrl() + "/v2/transactions" + query);
            TransactionPage result = call(c -> c.get().uri(uri).retrieve().body(TransactionPage.class));
            if (result == null || result.results() == null) break;
            all.addAll(result.results());
            int start = result.next() == null ? -1 : result.next().indexOf('?');
            query = start < 0 ? null : result.next().substring(start);
        }
        return all;
    }

    private <T> T call(Function<RestClient, T> request) {
        if (!enabled()) {
            throw new BusinessException("O Open Finance ainda não está disponível.");
        }
        try {
            return request.apply(authorized());
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 401 || e.getStatusCode().value() == 403) {
                // API key vencida antes da hora: tenta de novo uma vez com uma nova.
                invalidateApiKey();
                try {
                    return request.apply(authorized());
                } catch (RestClientResponseException retry) {
                    throw failure(retry);
                }
            }
            throw failure(e);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Falha ao chamar a Pluggy: {}", e.getMessage());
            throw new BusinessException(UNAVAILABLE);
        }
    }

    private BusinessException failure(RestClientResponseException e) {
        log.warn("Pluggy respondeu {}: {}", e.getStatusCode().value(), e.getResponseBodyAsString());
        if (e.getStatusCode().value() == 404) {
            return new BusinessException("Conexão não encontrada no Open Finance.");
        }
        return new BusinessException(UNAVAILABLE);
    }

    private RestClient authorized() {
        return restClient.mutate().defaultHeader("X-API-KEY", apiKey()).build();
    }

    private synchronized String apiKey() {
        if (apiKey == null || Instant.now().isAfter(apiKeyExpiresAt)) {
            AuthResponse auth = restClient.post().uri("/auth").contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("clientId", config.clientId(), "clientSecret", config.clientSecret()))
                    .retrieve().body(AuthResponse.class);
            if (auth == null || auth.apiKey() == null) {
                throw new BusinessException(UNAVAILABLE);
            }
            apiKey = auth.apiKey();
            apiKeyExpiresAt = Instant.now().plus(API_KEY_TTL);
        }
        return apiKey;
    }

    private synchronized void invalidateApiKey() {
        apiKey = null;
    }
}
