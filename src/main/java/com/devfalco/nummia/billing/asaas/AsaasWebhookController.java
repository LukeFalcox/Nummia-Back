package com.devfalco.nummia.billing.asaas;

import com.devfalco.nummia.billing.BillingService;
import com.devfalco.nummia.config.NummiaProperties;
import io.swagger.v3.oas.annotations.Hidden;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

/**
 * Recebe os eventos do Asaas (pagamento confirmado, vencido, estornado, assinatura removida...).
 * Configure em Asaas > Integrações > Webhooks apontando para /api/billing/webhook/asaas, com
 * o mesmo token de ASAAS_WEBHOOK_TOKEN.
 */
@Hidden
@Slf4j
@RestController
@RequestMapping("/api/billing/webhook")
@RequiredArgsConstructor
public class AsaasWebhookController {

    private final BillingService billing;
    private final NummiaProperties properties;

    @PostMapping("/asaas")
    public ResponseEntity<Void> receive(@RequestHeader(value = "asaas-access-token", required = false) String token,
                                        @RequestBody Map<String, Object> payload) {
        String expected = properties.billing().asaas().webhookToken();
        if (expected == null || expected.isBlank() || token == null
                || !MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8))) {
            log.warn("Webhook do Asaas recusado: token ausente ou inválido.");
            return ResponseEntity.status(401).build();
        }
        String event = String.valueOf(payload.get("event"));
        billing.handleWebhookEvent(event, subscriptionId(payload));
        // Sempre 200: o Asaas pausa a fila de webhooks quando recebe erros.
        return ResponseEntity.ok().build();
    }

    @SuppressWarnings("unchecked")
    private static String subscriptionId(Map<String, Object> payload) {
        if (payload.get("payment") instanceof Map<?, ?> payment && payment.get("subscription") instanceof String id) {
            return id;
        }
        if (payload.get("subscription") instanceof Map<?, ?> sub && sub.get("id") instanceof String id) {
            return id;
        }
        return null;
    }
}
