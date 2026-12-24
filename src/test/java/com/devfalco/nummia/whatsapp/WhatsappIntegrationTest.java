package com.devfalco.nummia.whatsapp;

import com.devfalco.nummia.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties = {
        "nummia.whatsapp.number=+55 11 90000-0000",
        "nummia.whatsapp.phone-number-id=111",
        "nummia.whatsapp.access-token=token",
        "nummia.whatsapp.app-secret=segredo",
        "nummia.whatsapp.verify-token=verifica",
        "nummia.whatsapp.max-replies-per-user-per-month=6",
        "nummia.whatsapp.max-replies-per-month=1000"
})
class WhatsappIntegrationTest extends IntegrationTest {

    private static final AtomicLong PHONES = new AtomicLong(5511900000001L);

    @MockitoBean
    WhatsappClient client;
    @Autowired
    JdbcTemplate jdbc;

    private String phone;

    @BeforeEach
    void newPhone() {
        phone = String.valueOf(PHONES.incrementAndGet());
    }

    @Test
    void metaVerifiesTheUrl() throws Exception {
        mvc.perform(get("/api/whatsapp/webhook").param("hub.mode", "subscribe")
                        .param("hub.verify_token", "verifica").param("hub.challenge", "12345"))
                .andExpect(status().isOk()).andExpect(content().string("12345"));
        mvc.perform(get("/api/whatsapp/webhook").param("hub.mode", "subscribe")
                        .param("hub.verify_token", "outro").param("hub.challenge", "12345"))
                .andExpect(status().isForbidden());
    }

    @Test
    void refusesForgedMessages() throws Exception {
        String body = payload(phone, null, "wamid.x", "text", "mercado 87", Instant.now());
        mvc.perform(post("/api/whatsapp/webhook").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/whatsapp/webhook").contentType(MediaType.APPLICATION_JSON).content(body)
                .header("X-Hub-Signature-256", "sha256=00")).andExpect(status().isUnauthorized());
        verify(client, never()).sendText(any(), any(), any());
    }

    @Test
    void connectsAndRegistersAnExpense() throws Exception {
        String token = registerUser();
        createAccount(token, "Banco", "1000");
        connect(token, phone, null);
        getJson(token, "/api/whatsapp").andExpect(jsonPath("$.connected").value(true))
                .andExpect(jsonPath("$.phone").value("•••• " + phone.substring(phone.length() - 4)));

        assertThat(send("mercado 87")).contains("Mercado", "R$ 87,00", "Alimentação · Banco");

        getJson(token, "/api/transactions").andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].description").value("Mercado"))
                .andExpect(jsonPath("$.content[0].amount").value(87.00))
                .andExpect(jsonPath("$.content[0].type").value("EXPENSE"))
                .andExpect(jsonPath("$.content[0].date").value(LocalDate.now(WhatsappMessageService.ZONE).toString()))
                .andExpect(jsonPath("$.content[0].createdBy").value(userId(token).toString()));
    }

    @Test
    void resentMessageIsRegisteredOnce() throws Exception {
        String token = registerUser();
        connect(token, phone, null);
        String body = payload(phone, null, "wamid." + UUID.randomUUID(), "text", "uber 20", Instant.now());
        deliver(body).andExpect(status().isOk());
        deliver(body).andExpect(status().isOk());
        getJson(token, "/api/transactions").andExpect(jsonPath("$.content", hasSize(1)));
    }

    @Test
    void createsWalletWhenThereIsNoAccount() throws Exception {
        String token = registerUser();
        connect(token, phone, null);
        assertThat(send("padaria 12,50")).contains("Carteira");
    }

    @Test
    void severalLinesAndUndo() throws Exception {
        String token = registerUser();
        createAccount(token, "Banco", "0");
        createAccount(token, "Nubank", "0");
        connect(token, phone, null);

        String reply = send("mercado 87 no nubank\nuber 20\ntênis 300 em 3x\nsem valor");
        assertThat(reply).contains("Mercado", "Nubank", "Uber", "Banco", "parcelada", "Não achei o valor");
        getJson(token, "/api/transactions").andExpect(jsonPath("$.content", hasSize(2)));

        assertThat(send("Desfazer")).contains("Mercado", "Uber");
        getJson(token, "/api/transactions").andExpect(jsonPath("$.content", hasSize(0)));
        assertThat(send("desfazer")).contains("Não achei nada");
    }

    @Test
    void usesTheChosenAccount() throws Exception {
        String token = registerUser();
        createAccount(token, "Banco A", "0");
        String b = createAccount(token, "Banco B", "0");
        putJson(token, "/api/whatsapp/default-account", "{\"accountId\":\"" + b + "\"}")
                .andExpect(status().isUnprocessableContent());
        connect(token, phone, null);
        putJson(token, "/api/whatsapp/default-account", "{\"accountId\":\"" + b + "\"}")
                .andExpect(status().isNoContent());
        assertThat(send("mercado 10")).contains("Banco B");

        String other = createAccount(registerUser(), "Alheia", "0");
        putJson(token, "/api/whatsapp/default-account", "{\"accountId\":\"" + other + "\"}")
                .andExpect(status().isNotFound());
    }

    @Test
    void lateMessageKeepsItsDateAndGetsNoReply() throws Exception {
        String token = registerUser();
        connect(token, phone, null);
        clearInvocations(client);
        Instant sent = Instant.now().minus(Duration.ofDays(2));
        deliver(payload(phone, null, "wamid." + UUID.randomUUID(), "text", "mercado 87", sent)).andExpect(status().isOk());
        verify(client, never()).sendText(any(), any(), any());
        getJson(token, "/api/transactions").andExpect(jsonPath("$.content[0].date")
                .value(LocalDate.ofInstant(sent, WhatsappMessageService.ZONE).toString()));
    }

    @Test
    void keepsRegisteringAfterTheReplyLimit() throws Exception {
        String token = registerUser();
        connect(token, phone, null); // 1ª resposta
        for (int i = 2; i <= 5; i++) assertThat(send("mercado " + i)).doesNotContain("última confirmação");
        assertThat(send("mercado 6")).contains("última confirmação");
        getJson(token, "/api/whatsapp").andExpect(jsonPath("$.repliesAvailable").value(false));

        clearInvocations(client);
        deliver(payload(phone, null, "wamid." + UUID.randomUUID(), "text", "mercado 7", Instant.now()));
        verify(client, never()).sendText(any(), any(), any());
        getJson(token, "/api/transactions").andExpect(jsonPath("$.content", hasSize(6)));
    }

    @Test
    void unknownSenderIsToldToConnectOnlyAFewTimes() throws Exception {
        for (int i = 0; i < WhatsappReplyBudget.MAX_FOR_UNKNOWN; i++) assertThat(send("mercado 87")).contains("não está conectado");
        clearInvocations(client);
        deliver(payload(phone, null, "wamid." + UUID.randomUUID(), "text", "mercado 87", Instant.now()));
        verify(client, never()).sendText(any(), any(), any());
    }

    @Test
    void codeExpiresAndWorksOnce() throws Exception {
        String token = registerUser();
        String message = code(token);
        jdbc.update("update whatsapp_links set code_expires_at = ? where user_id = ?",
                java.sql.Timestamp.from(Instant.now().minusSeconds(1)), userId(token));
        assertThat(send(message)).contains("não vale mais");

        message = code(token);
        assertThat(send(message)).contains("está conectado");
        newPhone();
        assertThat(send(message)).contains("não vale mais");
    }

    @Test
    void phoneMovesToTheLatestAccount() throws Exception {
        String first = registerUser();
        String second = registerUser();
        connect(first, phone, "BR.1" + phone);
        connect(second, phone, "BR.1" + phone);
        getJson(first, "/api/whatsapp").andExpect(jsonPath("$.connected").value(false));
        getJson(second, "/api/whatsapp").andExpect(jsonPath("$.connected").value(true));
    }

    @Test
    void recycledPhoneIsNotRecognized() throws Exception {
        String token = registerUser();
        connect(token, phone, "BR.A" + phone);
        clearInvocations(client);
        deliver(payload(phone, "BR.B" + phone, "wamid." + UUID.randomUUID(), "text", "mercado 87", Instant.now()));
        assertThat(lastReply()).contains("não está conectado");
        getJson(token, "/api/transactions").andExpect(jsonPath("$.content", hasSize(0)));
    }

    @Test
    void worksWithoutPhoneNumber() throws Exception {
        String token = registerUser();
        String id = "BR.U" + phone;
        connect(token, null, id);
        clearInvocations(client);
        deliver(payload(null, id, "wamid." + UUID.randomUUID(), "text", "mercado 87", Instant.now()));
        verify(client).sendText(eq(null), eq(id), any());
        getJson(token, "/api/transactions").andExpect(jsonPath("$.content", hasSize(1)));
    }

    @Test
    void householdMemberRegistersInTheSharedAccount() throws Exception {
        String owner = registerUser();
        String member = registerUser();
        createAccount(owner, "Casa", "0");
        jdbc.update("insert into household_members (id, owner_id, member_id, created_at) values (?, ?, ?, ?)",
                UUID.randomUUID(), userId(owner), userId(member), java.sql.Timestamp.from(Instant.now()));
        connect(member, phone, null);
        assertThat(send("mercado 87")).contains("Casa");
        getJson(owner, "/api/transactions").andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].createdBy").value(userId(member).toString()));
    }

    @Test
    void audioExplainsAndDisconnectStops() throws Exception {
        String token = registerUser();
        connect(token, phone, null);
        deliver(payload(phone, null, "wamid." + UUID.randomUUID(), "audio", null, Instant.now()));
        assertThat(lastReply()).contains("só leio texto");
        deleteReq(token, "/api/whatsapp").andExpect(status().isNoContent());
        assertThat(send("mercado 87")).contains("não está conectado");
    }

    @Test
    void requiresLogin() throws Exception {
        getJson(null, "/api/whatsapp").andExpect(status().isUnauthorized());
        postJson(null, "/api/whatsapp/link-code", "").andExpect(status().isUnauthorized());
    }

    private void connect(String token, String from, String metaUserId) throws Exception {
        deliver(payload(from, metaUserId, "wamid." + UUID.randomUUID(), "text", code(token), Instant.now()))
                .andExpect(status().isOk());
        assertThat(lastReply()).contains("está conectado");
    }

    private String code(String token) throws Exception {
        String body = postJson(token, "/api/whatsapp/link-code", "").andExpect(status().isOk())
                .andExpect(jsonPath("$.link", startsWith("https://wa.me/5511900000000?text=conectar%20")))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.message");
    }

    /** Envia um texto e devolve a resposta. */
    private String send(String text) throws Exception {
        clearInvocations(client);
        deliver(payload(phone, null, "wamid." + UUID.randomUUID(), "text", text, Instant.now())).andExpect(status().isOk());
        return lastReply();
    }

    private String lastReply() {
        ArgumentCaptor<String> reply = ArgumentCaptor.forClass(String.class);
        verify(client, atLeastOnce()).sendText(any(), any(), reply.capture());
        return reply.getValue();
    }

    private ResultActions deliver(String body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("segredo".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        return mvc.perform(post("/api/whatsapp/webhook")
                .contentType(MediaType.APPLICATION_JSON).content(bytes)
                .header("X-Hub-Signature-256", "sha256=" + HexFormat.of().formatHex(mac.doFinal(bytes))));
    }

    private static String payload(String from, String metaUserId, String id, String type, String text, Instant at) {
        String who = (from == null ? "" : "\"from\":\"" + from + "\",")
                + (metaUserId == null ? "" : "\"from_user_id\":\"" + metaUserId + "\",");
        String content = text == null ? "" : ",\"text\":{\"body\":\"" + text.replace("\n", "\\n") + "\"}";
        return """
                {"object":"whatsapp_business_account","entry":[{"id":"1","changes":[{"field":"messages","value":{
                "messaging_product":"whatsapp","metadata":{"display_phone_number":"5511900000000","phone_number_id":"111"},
                "messages":[{%s"id":"%s","timestamp":"%d","type":"%s"%s}]}}]}]}"""
                .formatted(who, id, at.getEpochSecond(), type, content);
    }

    private UUID userId(String token) throws Exception {
        String body = getJson(token, "/api/users/me").andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(body, "$.id"));
    }
}
