package com.devfalco.nummia.auth;

import com.devfalco.nummia.support.IntegrationTest;
import com.devfalco.nummia.user.User;
import com.devfalco.nummia.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SignupSourceIntegrationTest extends IntegrationTest {

    @Autowired
    UserRepository users;

    @Test
    void savesSignupSource() throws Exception {
        String longValue = "x".repeat(150);
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"Ana","email":"ana-origem@nummia.test","password":"senha1234",
                         "source":{"source":" instagram ","medium":"social","campaign":"lancamento",
                                   "content":"%s","referrer":""}}""".formatted(longValue)))
                .andExpect(status().isCreated());

        User user = users.findByEmailIgnoreCase("ana-origem@nummia.test").orElseThrow();
        assertThat(user.getSignupSource()).isEqualTo("instagram");
        assertThat(user.getSignupMedium()).isEqualTo("social");
        assertThat(user.getSignupCampaign()).isEqualTo("lancamento");
        assertThat(user.getSignupContent()).hasSize(100);
        assertThat(user.getSignupReferrer()).isNull();
    }

    @Test
    void registersWithoutSource() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"Bia","email":"bia-origem@nummia.test","password":"senha1234"}"""))
                .andExpect(status().isCreated());

        assertThat(users.findByEmailIgnoreCase("bia-origem@nummia.test").orElseThrow().getSignupSource()).isNull();
    }
}
