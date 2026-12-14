package com.devfalco.nummia.survey;

import com.devfalco.nummia.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UsageSurveyIntegrationTest extends IntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void notShownOnTheFirstDay() throws Exception {
        String token = registerUser();
        getJson(token, "/api/survey/usage").andExpect(status().isOk()).andExpect(jsonPath("$.pending").value(false));
    }

    @Test
    void answersOnceAndStopsAsking() throws Exception {
        String token = oldUser();
        getJson(token, "/api/survey/usage").andExpect(jsonPath("$.pending").value(true));

        postJson(token, "/api/survey/usage", """
                {"reasons":["DIVIDAS","ORGANIZAR","OUTRO"],"otherReason":"  meu contador indicou ",
                 "missing":"  integração com o banco "}""")
                .andExpect(status().isNoContent());

        getJson(token, "/api/survey/usage").andExpect(jsonPath("$.pending").value(false));
        Map<String, Object> row = jdbc.queryForMap(
                "select reasons, other_reason, missing, dismissed from usage_surveys where user_id = ?", userId(token));
        assertThat(row.get("reasons")).isEqualTo("ORGANIZAR,DIVIDAS,OUTRO");
        assertThat(row.get("other_reason")).isEqualTo("meu contador indicou");
        assertThat(row.get("missing")).isEqualTo("integração com o banco");
        assertThat(row.get("dismissed")).isEqualTo(false);

        postJson(token, "/api/survey/usage", """
                {"reasons":["CARTAO"]}""").andExpect(status().isConflict());
    }

    @Test
    void dismissStopsAsking() throws Exception {
        String token = oldUser();
        postJson(token, "/api/survey/usage/dismiss", "").andExpect(status().isNoContent());
        getJson(token, "/api/survey/usage").andExpect(jsonPath("$.pending").value(false));
    }

    @Test
    void validatesReasons() throws Exception {
        String token = oldUser();
        postJson(token, "/api/survey/usage", """
                {"reasons":[]}""").andExpect(status().isBadRequest());
        postJson(token, "/api/survey/usage", """
                {"reasons":["ORGANIZAR","DIVIDAS","CARTAO","FAMILIA"]}""").andExpect(status().isBadRequest());
        postJson(token, "/api/survey/usage", """
                {"reasons":["NAO_EXISTE"]}""").andExpect(status().isBadRequest());
        getJson(token, "/api/survey/usage").andExpect(jsonPath("$.pending").value(true));
    }

    @Test
    void requiresLogin() throws Exception {
        getJson(null, "/api/survey/usage").andExpect(status().isUnauthorized());
    }

    /** Usuário cadastrado há dois dias. */
    private String oldUser() throws Exception {
        String token = registerUser();
        jdbc.update("update users set created_at = ? where id = ?",
                Timestamp.from(Instant.now().minus(Duration.ofDays(2))), userId(token));
        return token;
    }

    private UUID userId(String token) throws Exception {
        String body = getJson(token, "/api/users/me").andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(body, "$.id"));
    }
}
