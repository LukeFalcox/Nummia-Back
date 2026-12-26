package com.devfalco.nummia.assistant.ai;

import com.devfalco.nummia.investment.AssetClass;
import com.devfalco.nummia.investment.dto.InvestmentAllocation;
import com.devfalco.nummia.investment.dto.InvestmentAllocation.Share;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class InvestmentGuideTest {

    private static final InvestmentAllocation WALLET = new InvestmentAllocation(new BigDecimal("1000.00"),
            BigDecimal.ZERO, null, false, List.of(new Share(AssetClass.FIXED_INCOME, new BigDecimal("1000.00"),
            new BigDecimal("100"), null)), null);

    private static Optional<AiReply> ask(String message) {
        var context = new FinancialContext(LocalDate.of(2026, 12, 26), "BRL", null, null, List.of(), List.of(),
                List.of(), List.of(), List.of(), WALLET);
        return InvestmentGuide.answer(new AiRequest(UUID.randomUUID(), message, List.of(), context));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            como funciona um fundo imobiliário?                 | Como funciona um fundo imobiliário
            como funciona o investimento em Tesouro Direto      | Como funciona o Tesouro Direto
            diferença de um fundo de papel para fundo de tijolo | Fundo de tijolo x fundo de papel
            FII de papel é bom?                                 | Fundo de tijolo x fundo de papel
            como funciona a renda fixa                          | Como funciona a renda fixa
            CDB que paga 110% do CDI                            | Como funciona a renda fixa
            sou iniciante, o que é renda fixa?                  | Renda fixa do jeito fácil
            o que são ações                                     | Como funciona a renda variável
            sou iniciante                                       | Vamos com calma
            quero começar a investir                            | Posso explicar cada tipo
            qual FII devo comprar?                              | Não indico qual comprar
            tenho 500 reais, qual fii comprar                   | Não indico qual comprar
            como está minha carteira?                           | R$ 1.000,00** investidos
            me explica como estão meus investimentos            | R$ 1.000,00** investidos
            quero investir 500 em FIIs                          | quem escolhe é você
            me recomenda um aporte                              | quem escolhe é você
            """)
    void answersAboutInvestments(String question, String expected) {
        assertThat(ask(question)).get().extracting(AiReply::reply).asString().contains(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Qual é o meu saldo?", "saldo da minha carteira", "quanto gastei com investimentos",
            "qual a minha renda este mês", "quais foram minhas transações", "como está a meta de investimentos",
            "qual o jeito mais fácil de economizar", "como está a divisão das contas da casa",
            "que ação devo tomar para gastar menos", "não entendi", "coloco 500 na conta"})
    void leavesOtherSubjectsAlone(String question) {
        assertThat(ask(question)).isEmpty();
    }

    /** Toda sugestão vira botão na tela: clicar nela tem que ter resposta. */
    @ParameterizedTest
    @EnumSource(InvestmentTopic.class)
    void suggestionsLeadSomewhere(InvestmentTopic topic) {
        for (String mode : List.of("", " no modo fácil", " no modo normal")) {
            AiReply reply = ask("Explica " + topic.title() + mode).orElseThrow();
            assertThat(reply.reply()).isEqualTo(topic.explain(mode.contains("fácil")));
            assertThat(reply.suggestions()).allSatisfy(s -> assertThat(ask(s)).isPresent());
        }
    }

    @Test
    void readsTargetInBothOrders() {
        var expected = Map.of(AssetClass.FIXED_INCOME, new BigDecimal("50"), AssetClass.REAL_ESTATE,
                new BigDecimal("30"), AssetClass.STOCKS, new BigDecimal("20"));
        assertThat(InvestmentTargetMessage.change("50% em renda fixa, 30% fundos imobiliários e 20% de ações")).contains(expected);
        assertThat(InvestmentTargetMessage.change("renda fixa 50% fiis 30% ações 20%")).contains(expected);
        assertThat(InvestmentTargetMessage.change("50% renda fixa, 30% FII e 20% renda variável")).contains(expected);
        assertThat(InvestmentTargetMessage.change("100% renda fixa")).isPresent();
        assertThat(InvestmentTargetMessage.change("50% renda fixa")).isEmpty();
        assertThat(InvestmentTargetMessage.change("CDB a 100% do CDI")).isEmpty();
    }

    @Test
    void splitGivesEveryCentAndNothingToClassesAboveTarget() {
        var wallet = new InvestmentAllocation(new BigDecimal("300.00"), null, null, true, List.of(
                new Share(AssetClass.REAL_ESTATE, new BigDecimal("300.00"), new BigDecimal("100"), new BigDecimal("33.34")),
                new Share(AssetClass.FIXED_INCOME, BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("33.33")),
                new Share(AssetClass.STOCKS, BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("33.33"))), null);
        var split = InvestmentGuide.split(wallet, new BigDecimal("100.01"));
        assertThat(split.get(wallet.shares().getFirst())).isEqualByComparingTo("0");
        assertThat(split.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo("100.01");
    }

    @Test
    void readsAmounts() {
        assertThat(InvestmentGuide.amount("vou aportar r$ 1.500,50")).isEqualByComparingTo("1500.50");
        assertThat(InvestmentGuide.amount("aporte de 2 mil")).isEqualByComparingTo("2000");
        assertThat(InvestmentGuide.amount("investir por 10 anos a 12%")).isNull();
        assertThat(InvestmentGuide.amount("investir no tesouro selic 2031")).isNull();
        assertThat(InvestmentGuide.amount("aporte em mxrf11")).isNull();
    }
}
