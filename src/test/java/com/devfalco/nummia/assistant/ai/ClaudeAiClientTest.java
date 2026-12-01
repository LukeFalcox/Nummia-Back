package com.devfalco.nummia.assistant.ai;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ClaudeAiClientTest {

    private static AiRequest.HistoryItem item(String role, String content) {
        return new AiRequest.HistoryItem(role, content);
    }

    @Test
    void conversationAlternatesRolesAndEndsWithTheQuestion() {
        var turns = ClaudeAiClient.conversation(List.of(
                item("user", "Qual meu saldo?"),
                item("assistant", "R$ 100,00."),
                item("user", "E as metas?"),
                item("assistant", "Uma meta ativa.")), "pergunta nova");

        assertThat(turns).extracting(ClaudeAiClient.Turn::user).containsExactly(true, false, true, false, true);
        assertThat(turns.getLast().text()).isEqualTo("pergunta nova");
    }

    @Test
    void conversationDropsLeadingAssistantAndMergesRepeatedRoles() {
        var turns = ClaudeAiClient.conversation(List.of(
                item("assistant", "Olá!"),
                item("user", "primeira"),
                item("user", "segunda"),
                item("system", "ignorar")), "terceira");

        assertThat(turns).hasSize(1);
        assertThat(turns.getFirst().user()).isTrue();
        assertThat(turns.getFirst().text()).isEqualTo("primeira\n\nsegunda\n\nterceira");
    }

    @Test
    void systemPromptKeepsTheAssistantReadOnlyAndInformative() {
        assertThat(ClaudeAiClient.SYSTEM_PROMPT)
                .contains("<dados_financeiros>")
                .contains("Não recomende investimentos")
                .contains("Você só consulta os dados");
    }
}
