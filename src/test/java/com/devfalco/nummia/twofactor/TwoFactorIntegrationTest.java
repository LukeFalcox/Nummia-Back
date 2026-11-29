package com.devfalco.nummia.twofactor;

import com.devfalco.nummia.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TwoFactorIntegrationTest extends IntegrationTest {

    private static final String PASSWORD = "senha1234";

    @Test
    void enableAndLoginWithAuthenticatorCodeAndRecoveryCode() throws Exception {
        String email = newEmail();
        String token = register(email);

        getJson(token, "/api/users/me/2fa").andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));

        String secret = setup(token);
        // código errado não ativa
        postJson(token, "/api/users/me/2fa/enable", code("000000"))
                .andExpect(status().isUnprocessableContent());

        String enabled = postJson(token, "/api/users/me/2fa/enable", code(totp(secret, 0)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> recovery = JsonPath.read(enabled, "$.recoveryCodes");
        assertThat(recovery).hasSize(10).allMatch(c -> c.matches("[a-z2-9]{5}-[a-z2-9]{5}"));

        getJson(token, "/api/users/me").andExpect(jsonPath("$.twoFactorEnabled").value(true));
        getJson(token, "/api/users/me/2fa").andExpect(jsonPath("$.recoveryCodesRemaining").value(10));

        // login agora pede o código: senha certa não devolve tokens
        String challenge = challenge(email);

        loginCode(challenge, "123456").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Código inválido."));
        // o mesmo código usado na ativação não pode ser reutilizado
        loginCode(challenge, totp(secret, 0)).andExpect(status().isUnauthorized());

        loginCode(challenge, totp(secret, 1)).andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.user.twoFactorEnabled").value(true));
        // o desafio é de uso único
        loginCode(challenge, totp(secret, -1)).andExpect(status().isUnauthorized());

        // código de recuperação funciona uma vez (com ou sem hífen, maiúsculas)
        String recoveryCode = recovery.getFirst();
        loginCode(challenge(email), recoveryCode.toUpperCase()).andExpect(status().isOk());
        loginCode(challenge(email), recoveryCode.replace("-", "")).andExpect(status().isUnauthorized());
        getJson(token, "/api/users/me/2fa").andExpect(jsonPath("$.recoveryCodesRemaining").value(9));
    }

    @Test
    void challengeIsInvalidatedAfterTooManyWrongCodes() throws Exception {
        String email = newEmail();
        String token = register(email);
        String secret = setup(token);
        postJson(token, "/api/users/me/2fa/enable", code(totp(secret, 0))).andExpect(status().isOk());

        String challenge = challenge(email);
        for (int i = 0; i < TwoFactorChallengeStore.MAX_ATTEMPTS; i++) {
            loginCode(challenge, "000000").andExpect(status().isUnauthorized());
        }
        // mesmo com o código certo, é preciso digitar a senha de novo
        loginCode(challenge, totp(secret, 1)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("A verificação expirou. Entre com seu e-mail e senha novamente."));
    }

    @Test
    void disableRequiresPasswordAndCode() throws Exception {
        String email = newEmail();
        String token = register(email);
        String secret = setup(token);
        postJson(token, "/api/users/me/2fa/enable", code(totp(secret, 0))).andExpect(status().isOk());

        postJson(token, "/api/users/me/2fa/disable", """
                {"password":"errada123","code":"%s"}""".formatted(totp(secret, 1)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Senha incorreta."));
        postJson(token, "/api/users/me/2fa/disable", """
                {"password":"%s","code":"000000"}""".formatted(PASSWORD))
                .andExpect(status().isUnprocessableContent());

        postJson(token, "/api/users/me/2fa/disable", """
                {"password":"%s","code":"%s"}""".formatted(PASSWORD, totp(secret, 1)))
                .andExpect(status().isNoContent());

        // login volta a devolver os tokens direto
        login(email).andExpect(status().isOk()).andExpect(jsonPath("$.accessToken").isNotEmpty());
        getJson(token, "/api/users/me/2fa").andExpect(jsonPath("$.enabled").value(false));
    }

    @Test
    void regenerateRecoveryCodesInvalidatesOldOnes() throws Exception {
        String email = newEmail();
        String token = register(email);
        String secret = setup(token);
        String enabled = postJson(token, "/api/users/me/2fa/enable", code(totp(secret, 0)))
                .andReturn().getResponse().getContentAsString();
        String oldCode = JsonPath.<List<String>>read(enabled, "$.recoveryCodes").getFirst();

        String regenerated = postJson(token, "/api/users/me/2fa/recovery-codes", code(totp(secret, 1)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String newCode = JsonPath.<List<String>>read(regenerated, "$.recoveryCodes").getFirst();

        loginCode(challenge(email), oldCode).andExpect(status().isUnauthorized());
        loginCode(challenge(email), newCode).andExpect(status().isOk());
    }

    @Test
    void setupIsRejectedWhenAlreadyEnabled() throws Exception {
        String token = register(newEmail());
        String secret = setup(token);
        postJson(token, "/api/users/me/2fa/enable", code(totp(secret, 0))).andExpect(status().isOk());
        postJson(token, "/api/users/me/2fa/setup", "{}").andExpect(status().isUnprocessableContent());
        postJson(token, "/api/users/me/2fa/enable", code(totp(secret, 1))).andExpect(status().isUnprocessableContent());
    }

    @Test
    void totpMatchesRfc6238TestVector() {
        // RFC 6238, apêndice B: segredo ASCII "12345678901234567890", T = 59 s -> 94287082 (8 dígitos)
        byte[] key = "12345678901234567890".getBytes();
        assertThat(Totp.generate(key, 59 / 30)).isEqualTo("287082");
        assertThat(Totp.base32Decode(Totp.base32Encode(key))).isEqualTo(key);
    }

    // ---------- helpers ----------

    private static String newEmail() {
        return "2fa-" + UUID.randomUUID() + "@nummia.test";
    }

    private String register(String email) throws Exception {
        String body = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Davi","email":"%s","password":"%s"}""".formatted(email, PASSWORD)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }

    private String setup(String token) throws Exception {
        String body = postJson(token, "/api/users/me/2fa/setup", "{}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.otpauthUri").value(org.hamcrest.Matchers.startsWith("otpauth://totp/Nummia")))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.secret");
    }

    private ResultActions login(String email) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email":"%s","password":"%s"}""".formatted(email, PASSWORD)));
    }

    private String challenge(String email) throws Exception {
        String body = login(email).andExpect(status().isOk())
                .andExpect(jsonPath("$.twoFactorRequired").value(true))
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.challengeToken");
    }

    private ResultActions loginCode(String challenge, String code) throws Exception {
        return mvc.perform(post("/api/auth/login/2fa").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"challengeToken":"%s","code":"%s"}""".formatted(challenge, code)));
    }

    private static String code(String code) {
        return "{\"code\":\"" + code + "\"}";
    }

    /** Código do app autenticador no intervalo atual + {@code offset} (dentro da janela de ±1). */
    private static String totp(String secret, int offset) {
        long step = Instant.now().getEpochSecond() / Totp.PERIOD_SECONDS + offset;
        return Totp.generate(Totp.base32Decode(secret), step);
    }
}
