package com.devfalco.nummia.push;

import com.devfalco.nummia.notification.NotificationService;
import com.devfalco.nummia.notification.NotificationType;
import com.devfalco.nummia.notification.Severity;
import com.devfalco.nummia.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.net.URI;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PushIntegrationTest extends IntegrationTest {

    private static final String KEYS = """
            "p256dh":"BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4",\
            "auth":"BTBZMqHH6r4Tts7J_aSIgg\"""";

    @MockitoBean
    private PushClient client;
    @Autowired
    private NotificationService notifications;
    @Autowired
    private PushSubscriptionRepository subscriptions;

    @BeforeEach
    void accept() {
        when(client.send(any(), any(), any())).thenReturn(PushClient.Result.SENT);
    }

    private static String endpoint() {
        return "https://fcm.googleapis.com/fcm/send/" + UUID.randomUUID();
    }

    private void subscribe(String token, String endpoint) throws Exception {
        postJson(token, "/api/push/subscriptions", "{\"endpoint\":\"%s\",%s}".formatted(endpoint, KEYS))
                .andExpect(status().isNoContent());
    }

    private UUID userId(String token) throws Exception {
        return UUID.fromString(JsonPath.read(getJson(token, "/api/users/me").andReturn().getResponse()
                .getContentAsString(), "$.id"));
    }

    private void notifyUser(UUID userId) {
        notifications.notify(userId, NotificationType.BILL_DUE, Severity.INFO, "Conta a pagar: Luz",
                "\"Luz\" vence hoje.", "teste:" + UUID.randomUUID());
    }

    @Test
    void sendsEveryNewNotificationToTheDevice() throws Exception {
        String token = registerUser();
        String endpoint = endpoint();
        subscribe(token, endpoint);
        notifyUser(userId(token));

        var authorization = ArgumentCaptor.forClass(String.class);
        var body = ArgumentCaptor.forClass(byte[].class);
        verify(client, timeout(5000)).send(eq(URI.create(endpoint)), authorization.capture(), body.capture());
        String key = JsonPath.read(getJson(token, "/api/push/key").andReturn().getResponse().getContentAsString(),
                "$.publicKey");
        assertThat(authorization.getValue()).startsWith("vapid t=").endsWith("k=" + key);
        assertThat(new String(body.getValue())).doesNotContain("Luz");
    }

    @Test
    void theProfileSwitchAndUnsubscribeStopTheMessages() throws Exception {
        String token = registerUser();
        String endpoint = endpoint();
        subscribe(token, endpoint);
        postJson(token, "/api/push/test", "{}").andExpect(jsonPath("$.sent").value(1));

        // Outra conta não remove o aparelho desta.
        postJson(registerUser(), "/api/push/subscriptions/remove", "{\"endpoint\":\"%s\"}".formatted(endpoint))
                .andExpect(status().isNoContent());
        assertThat(subscriptions.findByEndpoint(endpoint)).isPresent();
        postJson(token, "/api/push/subscriptions/remove", "{\"endpoint\":\"%s\"}".formatted(endpoint))
                .andExpect(status().isNoContent());
        postJson(token, "/api/push/test", "{}").andExpect(jsonPath("$.sent").value(0));
    }

    @Test
    void aDeviceBelongsToWhoeverSignedInLast() throws Exception {
        String endpoint = endpoint();
        String first = registerUser();
        subscribe(first, endpoint);
        subscribe(registerUser(), endpoint);
        notifyUser(userId(first));
        verify(client, after(500).never()).send(eq(URI.create(endpoint)), any(), any());
    }

    @Test
    void forgetsDevicesThatAreGone() throws Exception {
        String token = registerUser();
        String endpoint = endpoint();
        subscribe(token, endpoint);
        when(client.send(eq(URI.create(endpoint)), any(), any())).thenReturn(PushClient.Result.GONE);
        postJson(token, "/api/push/test", "{}").andExpect(jsonPath("$.sent").value(0));
        assertThat(subscriptions.findByEndpoint(endpoint)).isEmpty();
    }

    @Test
    void keepsOnlyTheLatestDevices() throws Exception {
        String token = registerUser();
        for (int i = 0; i < PushService.MAX_DEVICES + 2; i++) subscribe(token, endpoint());
        assertThat(subscriptions.findByUserIdOrderByUpdatedAtDesc(userId(token))).hasSize(PushService.MAX_DEVICES);
    }

    @Test
    void refusesAddressesThatAreNotPushServices() throws Exception {
        String token = registerUser();
        postJson(token, "/api/push/subscriptions", "{\"endpoint\":\"https://exemplo.com/x\",%s}".formatted(KEYS))
                .andExpect(status().is4xxClientError());
        getJson(null, "/api/push/key").andExpect(status().isUnauthorized());
        verify(client, never()).send(eq(URI.create("https://exemplo.com/x")), any(), any());
    }
}
