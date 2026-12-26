package com.devfalco.nummia.assistant;

import com.devfalco.nummia.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AssistantIntegrationTest extends IntegrationTest {

    @Test
    void answersWithLocalRulesAndKeepsHistory() throws Exception {
        String token = registerUser();
        String account = createAccount(token, "Conta", "1500");
        createTransaction(token, "EXPENSE", "320", LocalDate.now().toString(), account,
                categoryId(token, "EXPENSE", "Moradia"));

        postJson(token, "/api/assistant/chat", "{\"message\":\"Qual é o meu saldo?\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("LOCAL"))
                .andExpect(jsonPath("$.reply", containsString("1.180,00")));

        postJson(token, "/api/assistant/chat", "{\"message\":\"Onde eu mais gastei?\"}")
                .andExpect(jsonPath("$.reply", containsString("Moradia")));

        getJson(token, "/api/assistant/messages").andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[0].role").value("USER"));

        getJson(token, "/api/assistant/context")
                .andExpect(jsonPath("$.summary.expense").value(320.00))
                .andExpect(jsonPath("$.email").doesNotExist());

        deleteReq(token, "/api/assistant/messages").andExpect(status().isNoContent());
        getJson(token, "/api/assistant/messages").andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void readsWalletAndSplitsContributionByChosenTarget() throws Exception {
        String token = registerUser();
        chat(token, "Como estão meus investimentos?").andExpect(jsonPath("$.reply", containsString("Ainda não há")));
        invest(token, "CDB Banco X", "FIXED_INCOME", null, "2000");
        invest(token, "Fundo A", "EQUITY", "ABCD11", "7000");
        invest(token, "Energia unit", "EQUITY", "TAEE11", "1000");

        chat(token, "Como estão meus investimentos?")
                .andExpect(jsonPath("$.reply", containsString("Fundos imobiliários: R$ 7.000,00 (70%)")))
                .andExpect(jsonPath("$.reply", containsString("Ações e ETFs: R$ 1.000,00 (10%)")))
                .andExpect(jsonPath("$.reply", containsString("maior parte da carteira")))
                .andExpect(jsonPath("$.reply", containsString("Fundo A sozinho é 70%")));
        // sem divisão escolhida, não sugere nenhuma
        chat(token, "Onde coloco um aporte de R$ 500?")
                .andExpect(jsonPath("$.reply", containsString("quem escolhe é você")));

        chat(token, "Quero 50% renda fixa, 30% FIIs e 30% ações")
                .andExpect(jsonPath("$.reply", containsString("110%")));
        getJson(token, "/api/assistant/context").andExpect(jsonPath("$.investments.hasTarget").value(false));

        chat(token, "Quero 50% renda fixa, 30% FIIs e 20% ações")
                .andExpect(jsonPath("$.reply", containsString("Anotei")));
        // Total 11.000: faltam 3.500 em renda fixa e 1.200 em ações; FIIs já passaram.
        chat(token, "vou aportar 1.000")
                .andExpect(jsonPath("$.reply", containsString("Renda fixa: **R$ 744,69**")))
                .andExpect(jsonPath("$.reply", containsString("Ações e ETFs: **R$ 255,31**")))
                .andExpect(jsonPath("$.reply", not(containsString("Fundos imobiliários: **"))));

        // trocar a divisão por renda variável junta FIIs e ações
        chat(token, "60% renda fixa e 40% renda variável").andExpect(jsonPath("$.reply", containsString("Anotei")));
        getJson(token, "/api/assistant/context")
                .andExpect(jsonPath("$.investments.shares", hasSize(2)))
                .andExpect(jsonPath("$.investments.shares[0].assetClass").value("VARIABLE"))
                .andExpect(jsonPath("$.investments.shares[0].percent").value(80));

        chat(token, "apaga minha divisão").andExpect(status().isOk());
        getJson(token, "/api/assistant/context").andExpect(jsonPath("$.investments.hasTarget").value(false));
    }

    @Test
    void remembersTopicWhenAskedToSimplify() throws Exception {
        String token = registerUser();
        chat(token, "Qual a diferença de um fundo de papel para um fundo de tijolo?")
                .andExpect(jsonPath("$.reply", containsString("CRIs")));
        chat(token, "não entendi, explica mais fácil").andExpect(jsonPath("$.reply", containsString("pedacinho de um shopping")));
        // continua no modo fácil no próximo assunto
        chat(token, "e o tesouro direto?").andExpect(jsonPath("$.reply", containsString("do jeito fácil")));
        chat(token, "Explica Tesouro Direto no modo normal").andExpect(jsonPath("$.reply", containsString("Custódia da B3")));
    }

    private ResultActions chat(String token, String message) throws Exception {
        return postJson(token, "/api/assistant/chat", "{\"message\":\"%s\"}".formatted(message));
    }

    private void invest(String token, String name, String type, String code, String balance) throws Exception {
        postJson(token, "/api/investments", "{\"name\":\"%s\",\"type\":\"%s\",\"code\":%s,\"balance\":%s}"
                .formatted(name, type, code == null ? "null" : "\"" + code + "\"", balance)).andExpect(status().isCreated());
    }

    @Test
    void respectsUserPreference() throws Exception {
        String token = registerUser();
        putJson(token, "/api/users/me", "{\"name\":\"Teste\",\"aiAssistantEnabled\":false}").andExpect(status().isOk());
        postJson(token, "/api/assistant/chat", "{\"message\":\"oi\"}").andExpect(status().isUnprocessableContent());
    }
}
