package com.devfalco.nummia.auth;

import com.devfalco.nummia.security.turnstile.TurnstileClient;
import com.devfalco.nummia.security.turnstile.TurnstileFilter;
import com.devfalco.nummia.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Verificação anti-robô (Cloudflare Turnstile) nas rotas públicas de autenticação. */
@TestPropertySource(properties = "nummia.turnstile.secret-key=test-secret")
class TurnstileIntegrationTest extends IntegrationTest {

    @MockitoBean
    TurnstileClient turnstile;

    @Test
    void rejectsRequestsWithoutToken() throws Exception {
        register(null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CAPTCHA_FAILED"))
                .andExpect(jsonPath("$.detail").exists());
        verify(turnstile, never()).verify(anyString(), any());
    }

    @Test
    void rejectsInvalidToken() throws Exception {
        when(turnstile.verify(eq("token-ruim"), any())).thenReturn(TurnstileClient.Result.INVALID);
        register("token-ruim").andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/forgot-password").header(TurnstileFilter.HEADER, "token-ruim")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"a@nummia.test\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void acceptsValidTokenOnRegisterAndLogin() throws Exception {
        when(turnstile.verify(eq("token-bom"), any())).thenReturn(TurnstileClient.Result.VALID);
        String email = "captcha-" + UUID.randomUUID() + "@nummia.test";
        register("token-bom", email).andExpect(status().isCreated());
        mvc.perform(post("/api/auth/login").header(TurnstileFilter.HEADER, "token-bom")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"senha1234\"}".formatted(email)))
                .andExpect(status().isOk());
    }

    @Test
    void letsRequestsThroughWhenCloudflareIsUnavailable() throws Exception {
        when(turnstile.verify(eq("qualquer"), any())).thenReturn(TurnstileClient.Result.UNAVAILABLE);
        register("qualquer").andExpect(status().isCreated());
    }

    @Test
    void doesNotProtectOtherRoutes() throws Exception {
        // o link do e-mail já prova a posse da conta; refresh é chamado pelo app sem interação
        mvc.perform(post("/api/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"x\",\"newPassword\":\"novaSenha99\"}"))
                .andExpect(status().isUnprocessableContent());
        mvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"x\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void corsAllowsTheTokenHeader() throws Exception {
        mvc.perform(options("/api/auth/login")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "content-type,x-turnstile-token"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Headers",
                        containsStringIgnoringCase(TurnstileFilter.HEADER)));
    }

    private ResultActions register(String token) throws Exception {
        return register(token, "captcha-" + UUID.randomUUID() + "@nummia.test");
    }

    private ResultActions register(String token, String email) throws Exception {
        var request = post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"Caio","email":"%s","password":"senha1234"}""".formatted(email));
        if (token != null) {
            request = request.header(TurnstileFilter.HEADER, token);
        }
        return mvc.perform(request);
    }
}
