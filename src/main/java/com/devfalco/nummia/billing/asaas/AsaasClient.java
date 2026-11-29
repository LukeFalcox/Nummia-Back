package com.devfalco.nummia.billing.asaas;

import com.devfalco.nummia.billing.BillingCycle;
import com.devfalco.nummia.common.exception.BusinessException;
import com.devfalco.nummia.config.NummiaProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Cliente da API v3 do Asaas (clientes, assinaturas e cobranças).
 *
 * @see <a href="https://docs.asaas.com/reference">Referência da API do Asaas</a>
 */
@Slf4j
@Component
public class AsaasClient {

    /** Cobrança gerada pela assinatura. Status: PENDING, CONFIRMED, RECEIVED, OVERDUE, REFUNDED... */
    public record Payment(String id, String status, LocalDate dueDate, String invoiceUrl, BigDecimal value) {

        public boolean isPaid() {
            return "CONFIRMED".equals(status) || "RECEIVED".equals(status) || "RECEIVED_IN_CASH".equals(status);
        }

        public boolean isOpen() {
            return "PENDING".equals(status) || "OVERDUE".equals(status);
        }
    }

    record IdResponse(String id) {
    }

    record PaymentList(List<Payment> data) {
    }

    record ErrorResponse(List<ErrorItem> errors) {
    }

    record ErrorItem(String code, String description) {
    }

    private final NummiaProperties.Asaas config;
    private final RestClient restClient;
    private final JsonMapper jsonMapper;

    public AsaasClient(NummiaProperties properties, RestClient.Builder builder, JsonMapper jsonMapper) {
        this.config = properties.billing().asaas();
        this.jsonMapper = jsonMapper;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(20));
        this.restClient = builder
                .baseUrl(config.baseUrl())
                .requestFactory(factory)
                .defaultHeader("access_token", config.apiKey() == null ? "" : config.apiKey())
                .defaultHeader("User-Agent", "Nummia")
                .build();
    }

    public boolean enabled() {
        return config.enabled();
    }

    public String createCustomer(String name, String email, String cpfCnpj, String externalReference) {
        return call(() -> restClient.post().uri("/customers")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("name", name, "email", email, "cpfCnpj", cpfCnpj,
                        "externalReference", externalReference))
                .retrieve().body(IdResponse.class)).id();
    }

    /**
     * Cria a assinatura com forma de pagamento livre: na fatura, o cliente escolhe Pix, boleto
     * ou cartão. A primeira cobrança vence em {@code nextDueDate}.
     */
    public String createSubscription(String customerId, BillingCycle cycle, BigDecimal value,
                                     LocalDate nextDueDate, String description, String externalReference) {
        return call(() -> restClient.post().uri("/subscriptions")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("customer", customerId, "billingType", "UNDEFINED", "value", value,
                        "nextDueDate", nextDueDate.toString(), "cycle", cycle.name(),
                        "description", description, "externalReference", externalReference))
                .retrieve().body(IdResponse.class)).id();
    }

    public List<Payment> subscriptionPayments(String subscriptionId) {
        PaymentList list = call(() -> restClient.get()
                .uri("/subscriptions/{id}/payments?limit=100", subscriptionId)
                .retrieve().body(PaymentList.class));
        return list == null || list.data() == null ? List.of() : list.data();
    }

    public void cancelSubscription(String subscriptionId) {
        call(() -> restClient.delete().uri("/subscriptions/{id}", subscriptionId)
                .retrieve().toBodilessEntity());
    }

    private <T> T call(java.util.function.Supplier<T> request) {
        if (!enabled()) {
            throw new BusinessException("Pagamentos ainda não estão disponíveis. Tente novamente mais tarde.");
        }
        try {
            return request.get();
        } catch (RestClientResponseException e) {
            String detail = describe(e.getResponseBodyAsString());
            log.warn("Asaas respondeu {}: {}", e.getStatusCode().value(), detail);
            if (e.getStatusCode().is4xxClientError() && detail != null) {
                throw new BusinessException(detail);
            }
            throw new BusinessException("Não foi possível falar com o serviço de pagamentos. Tente novamente.");
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Falha ao chamar o Asaas: {}", e.getMessage());
            throw new BusinessException("Não foi possível falar com o serviço de pagamentos. Tente novamente.");
        }
    }

    private String describe(String body) {
        try {
            ErrorResponse error = jsonMapper.readValue(body, ErrorResponse.class);
            return error.errors() == null || error.errors().isEmpty() ? null : error.errors().getFirst().description();
        } catch (Exception e) {
            return null;
        }
    }
}
