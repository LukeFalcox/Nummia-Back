package com.devfalco.nummia.investment.news;

import com.devfalco.nummia.config.NummiaProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Lê os feeds RSS que os próprios veículos publicam. Usa só título, link e data; resumo, texto e
 * imagem do feed são ignorados. Antes de incluir um feed, conferir os termos do veículo: vários
 * (e o Google Notícias) só permitem uso pessoal.
 */
@Slf4j
@Component
public class NewsFeedClient {

    private static final int TIMEOUT_SECONDS = 30;

    /** Uma notícia como veio do feed, sem filtro. */
    public record Article(String url, String title, Instant publishedAt) {
    }

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL).build();
    private final List<String> feeds;
    private final String tickerFeed;

    public NewsFeedClient(NummiaProperties properties) {
        this.feeds = properties.news().feeds();
        this.tickerFeed = properties.news().tickerFeed();
    }

    /** Junta todos os feeds. Um feed fora do ar não atrapalha os outros; só falha se nenhum responder. */
    public List<Article> latest() throws IOException {
        List<Article> result = new ArrayList<>();
        int failures = 0;
        for (String feed : feeds) {
            try {
                result.addAll(parse(fetch(feed)));
            } catch (IOException e) {
                failures++;
                log.warn("Feed de notícias {} falhou: {}", feed, e.getMessage());
            }
        }
        if (failures == feeds.size()) throw new IOException("nenhum feed respondeu");
        return result;
    }

    /** Notícias marcadas pelo veículo com um código de negociação. Código sem página responde 404. */
    public List<Article> ofTicker(String ticker) throws IOException {
        return parse(fetch(tickerFeed.replace("{ticker}", ticker.toLowerCase(Locale.ROOT))));
    }

    private byte[] fetch(String feed) throws IOException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(feed))
                .header("Accept", "application/rss+xml, application/xml")
                .header("User-Agent", "Mozilla/5.0 (compatible; rss-reader/1.0)").GET().build();
        CompletableFuture<HttpResponse<byte[]>> call =
                http.sendAsync(request, HttpResponse.BodyHandlers.ofByteArray());
        try {
            // O timeout do HttpRequest não cobre o corpo; este cobre a resposta inteira.
            HttpResponse<byte[]> response = call.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (response.statusCode() != 200) throw new IOException("HTTP " + response.statusCode());
            return response.body();
        } catch (TimeoutException e) {
            call.cancel(true);
            throw new IOException("demorou demais", e);
        } catch (ExecutionException e) {
            throw new IOException(String.valueOf(e.getCause()), e);
        } catch (InterruptedException e) {
            call.cancel(true);
            Thread.currentThread().interrupt();
            throw new IOException("interrompido", e);
        }
    }

    static List<Article> parse(byte[] xml) throws IOException {
        NodeList items;
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            // Sem DTD não há entidade externa: o feed não consegue ler arquivos nem chamar endereços.
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            var builder = factory.newDocumentBuilder();
            builder.setErrorHandler(null);
            items = builder.parse(new ByteArrayInputStream(xml)).getElementsByTagName("item");
        } catch (SAXException | ParserConfigurationException e) {
            throw new IOException("resposta que não é RSS", e);
        }
        List<Article> result = new ArrayList<>();
        for (int i = 0; i < items.getLength(); i++) {
            Element item = (Element) items.item(i);
            try {
                result.add(new Article(text(item, "link"), text(item, "title"),
                        Instant.from(DateTimeFormatter.RFC_1123_DATE_TIME.parse(text(item, "pubDate")))));
            } catch (DateTimeParseException e) {
                // Sem data não dá para ordenar: fica de fora.
            }
        }
        return result;
    }

    private static String text(Element item, String tag) {
        NodeList found = item.getElementsByTagName(tag);
        return found.getLength() == 0 ? "" : found.item(0).getTextContent().replaceAll("\\s+", " ").strip();
    }
}
