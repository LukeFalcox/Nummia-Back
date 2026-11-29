package com.devfalco.nummia.auth;

import com.devfalco.nummia.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Limite de requisições por IP nas rotas públicas de autenticação. */
@TestPropertySource(properties = "nummia.auth-protection.rate-limit-enabled=true")
class AuthRateLimitIntegrationTest extends IntegrationTest {

    @Test
    void limitsLoginRequestsPerIp() throws Exception {
        // e-mails diferentes, para testar o limite por IP e não o bloqueio por e-mail
        for (int i = 0; i < 10; i++) {
            login("10.0.0.1", "ip-" + i + "@nummia.test").andExpect(status().isUnauthorized());
        }
        login("10.0.0.1", "ip-10@nummia.test")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.title").value("Muitas tentativas"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.startsWith(
                        "Muitas requisições a partir da sua rede.")));

        // outro IP não é afetado
        login("10.0.0.2", "ip-0@nummia.test").andExpect(status().isUnauthorized());
    }

    @Test
    void limitsForgotPasswordRequestsPerIp() throws Exception {
        for (int i = 0; i < 5; i++) {
            forgot("10.0.0.3").andExpect(status().isNoContent());
        }
        forgot("10.0.0.3").andExpect(status().isTooManyRequests());
    }

    @Test
    void doesNotLimitOtherRoutes() throws Exception {
        for (int i = 0; i < 15; i++) {
            mvc.perform(post("/api/auth/refresh").with(ip("10.0.0.4"))
                            .contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"x\"}"))
                    .andExpect(status().isUnauthorized());
        }
    }

    private ResultActions login(String ip, String email) throws Exception {
        return mvc.perform(post("/api/auth/login").with(ip(ip)).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email":"%s","password":"errada123"}""".formatted(email)));
    }

    private ResultActions forgot(String ip) throws Exception {
        return mvc.perform(post("/api/auth/forgot-password").with(ip(ip)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"ninguem@nummia.test\"}"));
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor ip(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }
}
