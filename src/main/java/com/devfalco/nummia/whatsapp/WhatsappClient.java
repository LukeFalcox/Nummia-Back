package com.devfalco.nummia.whatsapp;

import com.devfalco.nummia.config.NummiaProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/**
 * Envia respostas pela Cloud API da Meta. Só texto dentro da janela de 24 horas aberta pela
 * pessoa: o Nummia nunca inicia conversa, então não usa modelos (que são sempre pagos).
 */
@Slf4j
@Component
public class WhatsappClient {

    private final NummiaProperties.Whatsapp config;
    private final RestClient restClient;

    public WhatsappClient(NummiaProperties properties, RestClient.Builder builder) {
        this.config = properties.whatsapp();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = builder.baseUrl(config.baseUrl()).requestFactory(factory).build();
    }

    /** Falha no envio não desfaz o lançamento: só vai para o log, sem o texto nem o telefone. */
    public void sendText(String phone, String metaUserId, String text) {
        Map<String, Object> body = new HashMap<>();
        body.put("messaging_product", "whatsapp");
        body.put("recipient_type", "individual");
        if (phone != null) body.put("to", phone);
        else body.put("recipient", metaUserId);
        body.put("type", "text");
        body.put("text", Map.of("body", text, "preview_url", false));
        try {
            restClient.post().uri("/{id}/messages", config.phoneNumberId())
                    .header("Authorization", "Bearer " + config.accessToken())
                    .contentType(MediaType.APPLICATION_JSON).body(body)
                    .retrieve().toBodilessEntity();
        } catch (RestClientResponseException e) {
            log.warn("A Meta recusou uma resposta no WhatsApp: HTTP {}", e.getStatusCode().value());
        } catch (RuntimeException e) {
            log.warn("Não foi possível responder no WhatsApp: {}", e.getClass().getSimpleName());
        }
    }
}
