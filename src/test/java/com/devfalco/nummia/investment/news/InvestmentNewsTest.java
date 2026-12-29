package com.devfalco.nummia.investment.news;

import com.devfalco.nummia.config.NummiaProperties;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class InvestmentNewsTest {

    private static List<NewsFeedClient.Article> parse(String xml) throws IOException {
        return NewsFeedClient.parse(xml.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void readsTheFeed() throws Exception {
        assertThat(parse("""
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0"><channel><title>Feed</title><link>https://www.infomoney.com.br/</link>
                <item><title> FIIs &#8220;em alta&#8221; &amp; mais </title><link>https://www.infomoney.com.br/a/</link>
                  <pubDate>Tue, 22 Dec 2026 18:23:27 +0000</pubDate><description><![CDATA[<b>Resumo</b>]]></description></item>
                <item><title><![CDATA[Copom decide]]></title><link>https://agenciabrasil.ebc.com.br/b</link>
                  <pubDate>Sun, 27 Dec 2026 15:24:00 -0300</pubDate></item>
                <item><title>Sem data</title><link>https://www.infomoney.com.br/c/</link></item>
                </channel></rss>""")).containsExactly(
                new NewsFeedClient.Article("https://www.infomoney.com.br/a/", "FIIs “em alta” & mais",
                        Instant.parse("2026-12-22T18:23:27Z")),
                new NewsFeedClient.Article("https://agenciabrasil.ebc.com.br/b", "Copom decide",
                        Instant.parse("2026-12-27T18:24:00Z")));
    }

    @Test
    void refusesAnswersThatAreNotAPlainFeed() {
        assertThatThrownBy(() -> parse("Acesso negado")).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> parse("""
                <!DOCTYPE rss [<!ENTITY x SYSTEM "file:///etc/passwd">]>
                <rss><channel><item><title>&x;</title></item></channel></rss>""")).isInstanceOf(IOException.class);
    }

    @Test
    void oneBrokenFeedDoesNotStopTheOthers() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/ok", exchange -> {
            byte[] body = """
                    <rss><channel><item><title>FIIs em alta</title><link>https://www.infomoney.com.br/a/</link>
                    <pubDate>Tue, 22 Dec 2026 18:23:27 +0000</pubDate></item></channel></rss>"""
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            String base = "http://localhost:" + server.getAddress().getPort();
            assertThat(client(base + "/fora", base + "/ok").latest()).hasSize(1);
            assertThatThrownBy(() -> client(base + "/fora").latest()).isInstanceOf(IOException.class);
        } finally {
            server.stop(0);
        }
    }

    private static NewsFeedClient client(String... feeds) {
        NummiaProperties properties = mock(NummiaProperties.class);
        when(properties.news()).thenReturn(new NummiaProperties.News(true, List.of(feeds), feeds[0]));
        return new NewsFeedClient(properties);
    }

    @Test
    void sortsHeadlinesByTopic() {
        assertThat(NewsTopic.of("Fundo imobiliário HGLG11 compra galpão")).contains(NewsTopic.FII);
        assertThat(NewsTopic.of("Tesouro IPCA+ 2040 bate recorde")).contains(NewsTopic.TREASURY);
        assertThat(NewsTopic.of("CDB ou poupança: o que rende mais")).contains(NewsTopic.FIXED_INCOME);
        assertThat(NewsTopic.of("PETR4 paga dividendos")).contains(NewsTopic.STOCKS);
        assertThat(NewsTopic.of("Copom decide a taxa básica")).contains(NewsTopic.RATES);
        assertThat(NewsTopic.of("Tesouro divulga cronograma de leilões de títulos para 2027")).contains(NewsTopic.TREASURY);
        assertThat(NewsTopic.of("Boletim Focus eleva projeção de inflação")).contains(NewsTopic.RATES);
        assertThat(NewsTopic.of("Bolsa Família 2027: veja as datas")).isEmpty();
        assertThat(NewsTopic.of("Tesouro do navio é encontrado")).isEmpty();
    }
}
