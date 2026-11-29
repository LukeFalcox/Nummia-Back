package com.devfalco.nummia.auth;

import com.devfalco.nummia.email.EmailService;
import com.devfalco.nummia.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Bloqueio do login por e-mail após 5 senhas erradas (padrão de application.yml). */
class LoginProtectionIntegrationTest extends IntegrationTest {

    @MockitoBean
    EmailService emailService;

    @Test
    void locksEmailAfterTooManyWrongPasswordsEvenWithRightPassword() throws Exception {
        String email = newUser();
        for (int i = 0; i < 5; i++) {
            login(email, "errada123").andExpect(status().isUnauthorized());
        }
        login(email, "senha1234")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.startsWith(
                        "Muitas tentativas de login sem sucesso. Tente novamente em 15 minutos")));
        // o e-mail é comparado sem diferenciar maiúsculas
        login(email.toUpperCase(), "senha1234").andExpect(status().isTooManyRequests());
    }

    @Test
    void successfulLoginResetsTheCounter() throws Exception {
        String email = newUser();
        for (int i = 0; i < 4; i++) {
            login(email, "errada123").andExpect(status().isUnauthorized());
        }
        login(email, "senha1234").andExpect(status().isOk());
        for (int i = 0; i < 4; i++) {
            login(email, "errada123").andExpect(status().isUnauthorized());
        }
        login(email, "senha1234").andExpect(status().isOk());
    }

    @Test
    void unknownEmailIsLockedTheSameWaySoItDoesNotRevealAccounts() throws Exception {
        String email = "ninguem-" + UUID.randomUUID() + "@nummia.test";
        for (int i = 0; i < 5; i++) {
            login(email, "errada123").andExpect(status().isUnauthorized());
        }
        login(email, "errada123").andExpect(status().isTooManyRequests());
    }

    @Test
    void passwordResetUnlocksTheEmail() throws Exception {
        String email = newUser();
        for (int i = 0; i < 5; i++) {
            login(email, "errada123").andExpect(status().isUnauthorized());
        }
        login(email, "senha1234").andExpect(status().isTooManyRequests());

        mvc.perform(post("/api/auth/forgot-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isNoContent());
        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendPasswordReset(eq(email), anyString(), link.capture(), any(Duration.class));
        String token = URLDecoder.decode(link.getValue().substring(link.getValue().indexOf("token=") + 6),
                StandardCharsets.UTF_8);
        mvc.perform(post("/api/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + token + "\",\"newPassword\":\"novaSenha99\"}"))
                .andExpect(status().isNoContent());

        login(email, "novaSenha99").andExpect(status().isOk());
    }

    private String newUser() throws Exception {
        String email = "lock-" + UUID.randomUUID() + "@nummia.test";
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Bia","email":"%s","password":"senha1234"}""".formatted(email)))
                .andExpect(status().isCreated());
        return email;
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email":"%s","password":"%s"}""".formatted(email, password)));
    }
}
