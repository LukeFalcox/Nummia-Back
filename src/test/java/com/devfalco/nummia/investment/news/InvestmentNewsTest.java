package com.devfalco.nummia.investment.news;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InvestmentNewsTest {

    @Test
    void readsTheIndexAnswer() throws Exception {
        var articles = GdeltClient.parse("""
                {"articles":[
                  {"url":"https://exame.com/a","url_mobile":"","title":"FIIs \\_ em alta","seendate":"20261226T143000Z",
                   "socialimage":"","domain":"exame.com","language":"Portuguese","sourcecountry":"Brazil"},
                  {"url":"https://exame.com/b","title":"Sem data"}]}""");
        assertThat(articles).containsExactly(new GdeltClient.Article("https://exame.com/a", "FIIs _ em alta",
                Instant.parse("2026-12-26T14:30:00Z")));
        assertThat(GdeltClient.parse("{}")).isEmpty();
        assertThatThrownBy(() -> GdeltClient.parse("Please limit requests to one every 5 seconds"))
                .isInstanceOf(IOException.class);
    }

    @Test
    void sortsHeadlinesByTopic() {
        assertThat(NewsTopic.of("Fundo imobiliário HGLG11 compra galpão")).contains(NewsTopic.FII);
        assertThat(NewsTopic.of("Tesouro IPCA+ 2040 bate recorde")).contains(NewsTopic.TREASURY);
        assertThat(NewsTopic.of("CDB ou poupança: o que rende mais")).contains(NewsTopic.FIXED_INCOME);
        assertThat(NewsTopic.of("PETR4 paga dividendos")).contains(NewsTopic.STOCKS);
        assertThat(NewsTopic.of("Copom decide a taxa básica")).contains(NewsTopic.RATES);
        assertThat(NewsTopic.of("Tesouro do navio é encontrado")).isEmpty();
    }

    @Test
    void fixesTheSpacingOfTheIndex() {
        assertThat(InvestmentNewsService.cleanTitle("FIIs : R $ 1 , 5 bi ( recorde ) ! IPCA + cai"))
                .isEqualTo("FIIs: R$ 1,5 bi (recorde)! IPCA+ cai");
    }
}
