package com.devfalco.nummia.whatsapp;

import com.devfalco.nummia.config.NummiaProperties;
import io.swagger.v3.oas.annotations.Hidden;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

/**
 * Webhook da Cloud API do WhatsApp. Configure no app da Meta (WhatsApp > Configuração) apontando
 * para /api/whatsapp/webhook, com o token de WHATSAPP_VERIFY_TOKEN e o campo {@code messages}.
 */
@Hidden
@Slf4j
@RestController
@RequestMapping("/api/whatsapp/webhook")
@RequiredArgsConstructor
public class WhatsappWebhookController {

    /** Tipos que merecem resposta. Reações, avisos do sistema etc. são ignorados. */
    private static final Set<String> MEDIA = Set.of("audio", "image", "document", "video", "sticker", "location", "contacts");

    private final WhatsappMessageService service;
    private final WhatsappClient client;
    private final NummiaProperties properties;
    private final JsonMapper json;

    /** Conferência feita pela Meta ao cadastrar a URL. */
    @GetMapping
    public ResponseEntity<String> verify(@RequestParam(name = "hub.mode", required = false) String mode,
                                         @RequestParam(name = "hub.verify_token", required = false) String token,
                                         @RequestParam(name = "hub.challenge", required = false) String challenge) {
        if (!properties.whatsapp().enabled() || !"subscribe".equals(mode) || token == null || challenge == null
                || !challenge.matches("[A-Za-z0-9_-]{1,200}")
                || !same(properties.whatsapp().verifyToken(), token)) {
            return ResponseEntity.status(403).build();
        }
        return ResponseEntity.ok(challenge);
    }

    /**
     * Um erro inesperado vira 500 de propósito: a Meta reenvia depois, e o id da mensagem impede
     * que o que já entrou entre de novo.
     */
    @PostMapping
    public ResponseEntity<Void> receive(@RequestHeader(value = "X-Hub-Signature-256", required = false) String signature,
                                        @RequestBody byte[] body) {
        if (!properties.whatsapp().enabled() || signature == null || !same(sign(body), signature)) {
            log.warn("Webhook do WhatsApp recusado: assinatura ausente ou inválida.");
            return ResponseEntity.status(401).build();
        }
        for (IncomingMessage message : messages(body)) {
            service.handle(message)
                    .ifPresent(reply -> client.sendText(message.phone(), message.metaUserId(), reply));
        }
        return ResponseEntity.ok().build();
    }

    private List<IncomingMessage> messages(byte[] body) {
        List<IncomingMessage> list = new ArrayList<>();
        JsonNode root;
        try {
            root = json.readTree(body);
        } catch (JacksonException e) {
            log.warn("Webhook do WhatsApp com JSON inválido.");
            return list;
        }
        for (JsonNode entry : root.path("entry")) {
            for (JsonNode change : entry.path("changes")) {
                JsonNode value = change.path("value");
                if (!properties.whatsapp().phoneNumberId().equals(text(value.path("metadata"), "phone_number_id"))) continue;
                for (JsonNode m : value.path("messages")) {
                    String type = text(m, "type");
                    boolean isText = "text".equals(type);
                    String id = text(m, "id");
                    String phone = text(m, "from");
                    String metaUserId = text(m, "from_user_id");
                    if (id == null || (phone == null && metaUserId == null) || (!isText && !MEDIA.contains(String.valueOf(type)))) continue;
                    list.add(new IncomingMessage(id, phone, metaUserId,
                            isText ? String.valueOf(text(m.path("text"), "body")) : null, sentAt(text(m, "timestamp"))));
                }
            }
        }
        return list;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isString() && !value.asString().isBlank() ? value.asString() : null;
    }

    private static Instant sentAt(String seconds) {
        try {
            return seconds == null ? Instant.now() : Instant.ofEpochSecond(Long.parseLong(seconds));
        } catch (NumberFormatException e) {
            return Instant.now();
        }
    }

    private String sign(byte[] body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(properties.whatsapp().appSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return "sha256=" + HexFormat.of().formatHex(mac.doFinal(body));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean same(String expected, String received) {
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), received.getBytes(StandardCharsets.UTF_8));
    }
}
