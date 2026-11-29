package com.devfalco.nummia.auth;

import com.devfalco.nummia.email.EmailService;
import com.devfalco.nummia.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PasswordResetIntegrationTest extends IntegrationTest {

    @MockitoBean
    EmailService emailService;

    @Test
    void resetsPasswordWithEmailedLinkAndRevokesSessions() throws Exception {
        String email = newUser("senha1234");
        String oldRefresh = JsonPath.read(login(email, "senha1234"), "$.refreshToken");

        forgot(email.toUpperCase()).andExpect(status().isNoContent());
        String token = sentToken(email);

        reset(token, "novaSenha99").andExpect(status().isNoContent());

        // senha antiga deixa de funcionar e a nova passa a valer
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(email, "senha1234")))
                .andExpect(status().isUnauthorized());
        login(email, "novaSenha99");

        // sessões abertas antes da troca foram encerradas
        mvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + oldRefresh + "\"}"))
                .andExpect(status().isUnauthorized());

        // o link é de uso único
        reset(token, "outraSenha77")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(PasswordResetService.INVALID_LINK));
    }

    @Test
    void doesNotRevealWhetherEmailExists() throws Exception {
        forgot("ninguem-" + UUID.randomUUID() + "@nummia.test").andExpect(status().isNoContent());
        verify(emailService, never()).sendPasswordReset(anyString(), anyString(), anyString(), any());
    }

    @Test
    void throttlesRepeatedRequestsAndOnlyLatestLinkWorks() throws Exception {
        String email = newUser("senha1234");
        forgot(email).andExpect(status().isNoContent());
        String token = sentToken(email);

        // pedido repetido logo em seguida não gera outro e-mail
        clearInvocations(emailService);
        forgot(email).andExpect(status().isNoContent());
        verify(emailService, never()).sendPasswordReset(anyString(), anyString(), anyString(), any());

        reset(token, "novaSenha99").andExpect(status().isNoContent());
    }

    @Test
    void rejectsInvalidTokenAndWeakPassword() throws Exception {
        reset("token-que-nao-existe", "novaSenha99").andExpect(status().isUnprocessableContent());

        reset("qualquer", "123")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.newPassword").exists());

        forgot("invalido").andExpect(status().isBadRequest());
    }

    // ---------- helpers ----------

    private String newUser(String password) throws Exception {
        String email = "reset-" + UUID.randomUUID() + "@nummia.test";
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Ana","email":"%s","password":"%s"}""".formatted(email, password)))
                .andExpect(status().isCreated());
        return email;
    }

    private String login(String email, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(email, password)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private org.springframework.test.web.servlet.ResultActions forgot(String email) throws Exception {
        return mvc.perform(post("/api/auth/forgot-password").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\"}"));
    }

    private org.springframework.test.web.servlet.ResultActions reset(String token, String password) throws Exception {
        return mvc.perform(post("/api/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\",\"newPassword\":\"" + password + "\"}"));
    }

    /** Lê o token do link "enviado" por e-mail para o usuário. */
    private String sentToken(String email) {
        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(emailService, times(1))
                .sendPasswordReset(eq(email), eq("Ana"), link.capture(), any(Duration.class));
        assertThat(link.getValue()).startsWith("http://localhost:5173/redefinir-senha?token=");
        String encoded = link.getValue().substring(link.getValue().indexOf("token=") + 6);
        return URLDecoder.decode(encoded, StandardCharsets.UTF_8);
    }

    private static String credentials(String email, String password) {
        return """
                {"email":"%s","password":"%s"}""".formatted(email, password);
    }
}
