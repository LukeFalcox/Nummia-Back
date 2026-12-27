package com.devfalco.nummia.push;

import com.devfalco.nummia.common.exception.BusinessException;
import com.devfalco.nummia.household.HouseholdMember;
import com.devfalco.nummia.household.HouseholdMemberRepository;
import com.devfalco.nummia.notification.NotificationCreatedEvent;
import com.devfalco.nummia.notification.NotificationType;
import com.devfalco.nummia.user.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Leva os avisos do sino para os aparelhos em que a pessoa ativou as notificações. */
@Slf4j
@Service
@RequiredArgsConstructor
public class PushService {

    static final int MAX_DEVICES = 10;

    /** Serviços de push dos navegadores. O servidor não envia nada para outros endereços. */
    private static final List<String> HOSTS = List.of(
            "fcm.googleapis.com", "push.services.mozilla.com", "push.apple.com", "notify.windows.com");

    private final PushSubscriptionRepository subscriptions;
    private final HouseholdMemberRepository members;
    private final UserRepository users;
    private final VapidKeys keys;
    private final PushClient client;
    private final JsonMapper json;

    public String publicKey() {
        return keys.publicKey();
    }

    @Transactional
    public void subscribe(UUID userId, String endpoint, String p256dh, String auth) {
        if (!isPushService(endpoint)) {
            throw new BusinessException("Este navegador usa um serviço de notificações que o Nummia não conhece.");
        }
        if (!WebPushCrypto.isValidDeviceKey(p256dh, auth)) {
            throw new BusinessException("O navegador enviou um registro de notificações inválido.");
        }
        // O endereço é do aparelho: se outra conta usava o mesmo, passa a ser desta.
        PushSubscription s = subscriptions.findByEndpoint(endpoint).orElseGet(PushSubscription::new);
        s.setUserId(userId);
        s.setEndpoint(endpoint);
        s.setP256dh(p256dh);
        s.setAuth(auth);
        subscriptions.saveAndFlush(s);
        subscriptions.findByUserIdOrderByUpdatedAtDesc(userId).stream()
                .filter(other -> !other.getId().equals(s.getId()))
                .skip(MAX_DEVICES - 1L)
                .forEach(subscriptions::delete);
    }

    public void unsubscribe(UUID userId, String endpoint) {
        subscriptions.deleteByEndpointAndUserId(endpoint, userId);
    }

    /** Aviso de teste nos aparelhos da própria pessoa. Devolve quantos receberam. */
    public int sendTest(UUID userId) {
        return deliver(List.of(userId), new PushMessage("Notificações ativadas",
                "É assim que o Nummia vai avisar sobre contas, limites e metas.", "/dashboard", "teste"));
    }

    @Async
    @TransactionalEventListener
    public void onNotification(NotificationCreatedEvent event) {
        try {
            // Quem participa da conta de outra pessoa não vê os próprios dados: não avisa sobre eles.
            if (members.findOwnerIdByMemberId(event.userId()).isPresent()) return;
            List<UUID> people = new ArrayList<>(List.of(event.userId()));
            members.findByOwnerIdOrderByCreatedAt(event.userId()).stream()
                    .map(HouseholdMember::getMemberId).forEach(people::add);
            // Notícia é escolha de cada um, mesmo na conta família.
            if (NotificationType.INVESTMENT_NEWS.name().equals(event.type())) {
                people.retainAll(users.findIdsWithNewsAlerts());
            }
            deliver(people, new PushMessage(event.title(), event.message(), urlFor(event.type()),
                    event.notificationId().toString()));
        } catch (RuntimeException e) {
            log.warn("Falha ao enviar notificação aos aparelhos: {}", e.getMessage());
        }
    }

    private int deliver(List<UUID> people, PushMessage message) {
        List<PushSubscription> devices = subscriptions.findActive(people);
        if (devices.isEmpty()) return 0;
        byte[] payload = json.writeValueAsString(message).getBytes(StandardCharsets.UTF_8);
        int sent = 0;
        for (PushSubscription device : devices) {
            try {
                URI endpoint = URI.create(device.getEndpoint());
                byte[] body = WebPushCrypto.encrypt(payload, WebPushCrypto.decodeBase64Url(device.getP256dh()),
                        WebPushCrypto.decodeBase64Url(device.getAuth()));
                switch (client.send(endpoint, keys.authorization(endpoint), body)) {
                    case SENT -> sent++;
                    case GONE -> subscriptions.deleteByEndpoint(device.getEndpoint());
                    case FAILED -> { }
                }
            } catch (GeneralSecurityException e) {
                log.warn("Falha ao cifrar notificação: {}", e.getMessage());
            }
        }
        return sent;
    }

    static boolean isPushService(String endpoint) {
        try {
            URI uri = URI.create(endpoint);
            String host = uri.getHost();
            return "https".equals(uri.getScheme()) && host != null && uri.getUserInfo() == null
                    && (uri.getPort() == -1 || uri.getPort() == 443)
                    && HOSTS.stream().anyMatch(h -> host.equals(h) || host.endsWith("." + h));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** Tela que resolve o aviso. Por nome, para um tipo novo abrir o painel em vez de quebrar. */
    static String urlFor(String type) {
        return switch (type) {
            case "BUDGET_WARNING", "BUDGET_EXCEEDED" -> "/categorias";
            case "GOAL_NEAR", "GOAL_COMPLETED", "GOAL_AUTO_CONTRIBUTION" -> "/metas";
            case "BILL_DUE" -> "/contas-a-pagar";
            case "RECURRING_EXPENSE", "RECURRING_CREATED" -> "/movimentacoes";
            case "MONTHLY_SUMMARY" -> "/relatorios";
            case "B3_IMPORT_REMINDER" -> "/investimentos?importar=b3";
            case "INVESTMENT_NEWS" -> "/investimentos?aba=noticias";
            default -> "/dashboard";
        };
    }
}
