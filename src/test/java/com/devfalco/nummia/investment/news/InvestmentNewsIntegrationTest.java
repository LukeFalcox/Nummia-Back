package com.devfalco.nummia.investment.news;

import com.devfalco.nummia.household.HouseholdMember;
import com.devfalco.nummia.household.HouseholdMemberRepository;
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
import static org.hamcrest.Matchers.containsString;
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
                article("https://www.infomoney.com.br/velha", "FIIs de dois meses atrás", 24 * 60));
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
