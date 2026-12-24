package com.devfalco.nummia.whatsapp;

import com.devfalco.nummia.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Sem as credenciais da Meta, nada fica exposto. */
class WhatsappDisabledTest extends IntegrationTest {

    @Test
    void offByDefault() throws Exception {
        String token = registerUser();
        getJson(token, "/api/whatsapp").andExpect(status().isOk()).andExpect(jsonPath("$.available").value(false));
        postJson(token, "/api/whatsapp/link-code", "").andExpect(status().isUnprocessableContent());
        mvc.perform(post("/api/whatsapp/webhook").contentType(MediaType.APPLICATION_JSON).content("{}")
                .header("X-Hub-Signature-256", "sha256=00")).andExpect(status().isUnauthorized());
    }
}
