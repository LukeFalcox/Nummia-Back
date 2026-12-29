package com.devfalco.nummia.investment.news;

import com.devfalco.nummia.household.HouseholdMember;
import com.devfalco.nummia.household.HouseholdMemberRepository;
import com.devfalco.nummia.investment.InvestmentRepository;
import com.devfalco.nummia.push.PushClient;
import com.devfalco.nummia.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InvestmentNewsIntegrationTest extends IntegrationTest {

    @MockitoBean
    private PushClient push;
    @Autowired
    private InvestmentNewsService service;
    @Autowired
    private InvestmentNewsRepository repository;
    @Autowired
    private HouseholdMemberRepository members;
    @Autowired
    private InvestmentRepository investments;

    @BeforeEach
    void clean() {
        repository.deleteAll();
        when(push.send(any(), any(), any())).thenReturn(PushClient.Result.SENT);
    }

    private static NewsFeedClient.Article article(String url, String title, int hoursAgo) {
        return new NewsFeedClient.Article(url, title, Instant.now().minus(Duration.ofHours(hoursAgo)));
    }

    private UUID userId(String token) throws Exception {
        return UUID.fromString(JsonPath.read(getJson(token, "/api/users/me").andReturn().getResponse()
                .getContentAsString(), "$.id"));
    }

    private URI subscribe(String token) throws Exception {
        String endpoint = "https://fcm.googleapis.com/fcm/send/" + UUID.randomUUID();
        postJson(token, "/api/push/subscriptions", """
                {"endpoint":"%s","p256dh":"BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4",\
                "auth":"BTBZMqHH6r4Tts7J_aSIgg"}""".formatted(endpoint)).andExpect(status().isNoContent());
        return URI.create(endpoint);
    }

    private void enableAlerts(String token) throws Exception {
        putJson(token, "/api/investments/news/alerts", "{\"enabled\":true}").andExpect(status().isOk());
    }

    @Test
    void keepsOnlyKnownOutletsAndInvestmentHeadlinesOnce() throws Exception {
        var articles = List.of(
                article("https://www.infomoney.com.br/fii", "Fundos imobiliários: IFIX sobe 1,2%", 1),
                article("https://agenciabrasil.ebc.com.br/td", "Tesouro Direto paga mais", 2),
                // Mesma matéria em outro endereço, site desconhecido, assunto alheio e link que não é da web.
                article("https://www.infomoney.com.br/td", "Tesouro Direto paga mais", 2),
                article("https://ganhe-dinheiro.example/fii", "Este FII vai triplicar", 1),
                article("https://infomoney.com.br.example.com/x", "Este FII vai triplicar", 1),
                article("https://www.infomoney.com.br/bolsa", "Bolsa Família tem novo calendário", 1),
                article("javascript:alert(1)//infomoney.com.br", "FIIs em alta", 1),
                article("https://www.infomoney.com.br/velha", "FIIs de quatro meses atrás", 24 * 120));
        assertThat(service.save(articles)).isEqualTo(2);
        assertThat(service.save(articles)).isZero();

        String token = registerUser();
        getJson(token, "/api/investments/news").andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].title").value("Fundos imobiliários: IFIX sobe 1,2%"))
                .andExpect(jsonPath("$.content[0].source").value("InfoMoney"));
        getJson(token, "/api/investments/news?topic=TREASURY")
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].source").value("Agência Brasil"));
        getJson(null, "/api/investments/news").andExpect(status().isUnauthorized());
    }

    @Test
    void filtersByWhatThePersonHas() throws Exception {
        service.save(List.of(
                article("https://www.infomoney.com.br/1", "FII HGLG11 paga dividendos", 30),
                article("https://www.infomoney.com.br/2", "FII RBVA11 compra imóvel", 2),
                article("https://www.infomoney.com.br/3", "FIIs batem recorde", 3),
                article("https://www.infomoney.com.br/4", "Ibovespa fecha em alta", 4)));
        String token = registerUser();
        getJson(token, "/api/investments/news?mine=true").andExpect(jsonPath("$.content.length()").value(0));

        postJson(token, "/api/investments", """
                {"name":"Pátria Log","type":"EQUITY","code":"HGLG11","balance":1000}""")
                .andExpect(status().is2xxSuccessful());
        getJson(token, "/api/investments/news?mine=true&size=1")
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.last").value(false))
                .andExpect(jsonPath("$.content[0].cited[0]").value("HGLG11"));
        getJson(token, "/api/investments/news?mine=true&size=1&page=1")
                .andExpect(jsonPath("$.content[0].title").value("FIIs batem recorde"))
                .andExpect(jsonPath("$.last").value(true));
        getJson(token, "/api/investments/news?mine=true&topic=STOCKS").andExpect(jsonPath("$.content.length()").value(0));
        getJson(token, "/api/investments/news").andExpect(jsonPath("$.content.length()").value(4));
        assertThat(investments.findTradedNames()).contains("HGLG11 Pátria Log");
    }

    @Test
    void eachPersonChoosesTheVideoChannels() throws Exception {
        String token = registerUser();
        String other = registerUser();
        putJson(token, "/api/investments/news/videos/hidden", "{\"channels\":[\"SUNO\",\"PRIMO_RICO\"]}")
                .andExpect(status().isOk());
        getJson(token, "/api/investments/news/videos")
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.channels[?(@.hidden == true)].id",
                        containsInAnyOrder("SUNO", "PRIMO_RICO")));
        getJson(other, "/api/investments/news/videos")
                .andExpect(jsonPath("$.channels[?(@.hidden == true)]", empty()));
        putJson(token, "/api/investments/news/videos/hidden", "{\"channels\":[\"OUTRO\"]}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void onlyWhoOptsInIsNotifiedAndOnlyOncePerDay() throws Exception {
        String reader = registerUser();
        String other = registerUser();
        getJson(reader, "/api/investments/news/alerts").andExpect(jsonPath("$.enabled").value(false));
        enableAlerts(reader);
        getJson(reader, "/api/investments/news/alerts").andExpect(jsonPath("$.enabled").value(true));
        URI readerDevice = subscribe(reader);
        URI otherDevice = subscribe(other);

        LocalDate day = LocalDate.now();
        service.sendDigest(day);
        getJson(reader, "/api/notifications").andExpect(jsonPath("$.content.length()").value(0));

        service.save(List.of(
                article("https://www.infomoney.com.br/a", "Ibovespa fecha em alta", 1),
                article("https://www.infomoney.com.br/b", "FIIs que pagam hoje", 5)));
        service.sendDigest(day);
        service.sendDigest(day);

        getJson(reader, "/api/notifications")
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].type").value("INVESTMENT_NEWS"))
                .andExpect(jsonPath("$.content[0].message").value(
                        containsString("FIIs que pagam hoje (InfoMoney) • Ibovespa fecha em alta (InfoMoney)")));
        getJson(other, "/api/notifications").andExpect(jsonPath("$.content.length()").value(0));
        verify(push, timeout(5000)).send(eq(readerDevice), any(), any());
        verify(push, after(300).never()).send(eq(otherDevice), any(), any());
    }

    @Test
    void inAFamilyAccountEachPersonChooses() throws Exception {
        String owner = registerUser();
        String member = registerUser();
        HouseholdMember m = new HouseholdMember();
        m.setOwnerId(userId(owner));
        m.setMemberId(userId(member));
        m.setCreatedAt(Instant.now());
        members.save(m);
        URI ownerDevice = subscribe(owner);
        URI memberDevice = subscribe(member);
        enableAlerts(member);

        service.save(List.of(article("https://www.infomoney.com.br/c", "Copom mantém a Selic", 1)));
        service.sendDigest(LocalDate.now());

        verify(push, timeout(5000)).send(eq(memberDevice), any(), any());
        verify(push, after(300).never()).send(eq(ownerDevice), any(), any());
        getJson(member, "/api/notifications/unread-count").andExpect(jsonPath("$.count").value(1));
        getJson(owner, "/api/notifications/unread-count").andExpect(jsonPath("$.count").value(0));
        getJson(owner, "/api/notifications").andExpect(jsonPath("$.content.length()").value(0));
    }
}
