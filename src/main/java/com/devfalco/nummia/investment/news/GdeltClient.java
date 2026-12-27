package com.devfalco.nummia.investment.news;

import com.devfalco.nummia.config.NummiaProperties;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.json.JsonReadFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * Índice aberto de notícias do GDELT Project. Não pede chave, é grátis e os termos aceitam uso
 * comercial, com citação e link para gdeltproject.org (na aba). O Google Notícias não serve: os
 * termos dele só permitem uso pessoal.
 *
 * <p>O serviço recusa pedidos com frequência (HTTP 429, texto puro). Quem chama tenta de novo depois.
 *
 * @see <a href="https://blog.gdeltproject.org/gdelt-doc-2-0-api-debuts/">DOC 2.0 API</a>
 */
@Component
public class GdeltClient {

    /** Uma consulta só, para não esbarrar no limite de pedidos. O assunto sai do título, em NewsTopic. */
    private static final String QUERY = "(\"fundos imobiliários\" OR \"fundo imobiliário\" OR fiis OR ifix"
            + " OR \"tesouro direto\" OR \"renda fixa\" OR ibovespa OR dividendos OR selic)"
            + " sourcelang:portuguese sourcecountry:brazil";
    private static final DateTimeFormatter SEEN =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);

    /** Uma notícia como veio do índice, sem filtro. */
    public record Article(String url, String title, Instant seenAt) {
    }

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    // Os títulos às vezes trazem barras invertidas que não são JSON válido.
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(JsonReadFeature.ALLOW_BACKSLASH_ESCAPING_ANY_CHARACTER)
            .enable(JsonReadFeature.ALLOW_UNESCAPED_CONTROL_CHARS)
            .build();
    private final String baseUrl;

    public GdeltClient(NummiaProperties properties) {
        this.baseUrl = properties.news().baseUrl();
    }

    /** Notícias dos últimos dois dias, das mais novas para as mais antigas. */
    public List<Article> latest() throws IOException {
        URI uri = URI.create(baseUrl + "?mode=artlist&format=json&sort=datedesc&maxrecords=250&timespan=2d&query="
                + URLEncoder.encode(QUERY, StandardCharsets.UTF_8));
        HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json").GET().build();
        try {
            HttpResponse<String> response =
                    http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) throw new IOException("HTTP " + response.statusCode());
            return parse(response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrompido", e);
        }
    }

    static List<Article> parse(String body) throws IOException {
        JsonNode articles;
        try {
            articles = JSON.readTree(body).path("articles");
        } catch (JacksonException e) {
            // Erros de consulta chegam como texto, com HTTP 200.
            throw new IOException("resposta que não é JSON", e);
        }
        List<Article> result = new ArrayList<>();
        for (JsonNode a : articles) {
            try {
                result.add(new Article(a.path("url").asString(""), a.path("title").asString(""),
                        Instant.from(SEEN.parse(a.path("seendate").asString("")))));
            } catch (DateTimeParseException e) {
                // Sem data não dá para ordenar: fica de fora.
            }
        }
        return result;
    }
}
