package com.devfalco.nummia.investment.news;

import com.devfalco.nummia.config.NummiaProperties;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

/**
 * YouTube Data API v3, o caminho que os termos do YouTube permitem num app pago. É grátis até
 * 10.000 unidades por dia; cada chamada daqui custa 1. O feed RSS do canal não serve: responde
 * 404 com frequência para servidores.
 *
 * @see <a href="https://developers.google.com/youtube/terms/developer-policies">Regras de uso</a>
 */
@Component
public class YoutubeClient {

    /** O máximo de uma página: há canais em que quase tudo é Short. */
    private static final int VIDEOS_PER_CHANNEL = 50;

    public record Video(String id, VideoChannel channel, String title, Instant publishedAt) {
    }

    private final RestClient http;
    private final boolean configured;

    public YoutubeClient(NummiaProperties properties) {
        var youtube = properties.youtube();
        var factory = new JdkClientHttpRequestFactory();
        factory.setReadTimeout(Duration.ofSeconds(20));
        this.configured = !youtube.apiKey().isBlank();
        this.http = RestClient.builder().requestFactory(factory).baseUrl(youtube.baseUrl())
                // No cabeçalho, a chave não aparece em mensagem de erro nem em log de endereço.
                .defaultHeader("X-Goog-Api-Key", youtube.apiKey()).build();
    }

    public boolean configured() {
        return configured;
    }

    /** Últimos envios do canal, sem Shorts e sem transmissões que ainda não terminaram. */
    public List<Video> latest(VideoChannel channel) {
        List<Video> uploads = items("/playlistItems?part=snippet,contentDetails&maxResults={max}&playlistId={id}",
                VIDEOS_PER_CHANNEL, channel.uploadsPlaylist()).stream()
                .filter(i -> i.path("contentDetails").hasNonNull("videoPublishedAt"))
                .map(i -> new Video(i.path("contentDetails").path("videoId").asString(""), channel,
                        i.path("snippet").path("title").asString(""),
                        Instant.parse(i.path("contentDetails").path("videoPublishedAt").asString(""))))
                .toList();
        if (uploads.isEmpty()) return uploads;
        Map<String, Duration> durations = new HashMap<>();
        items("/videos?part=contentDetails&id={ids}",
                uploads.stream().map(Video::id).collect(Collectors.joining(",")))
                .forEach(v -> durations.put(v.path("id").asString(""),
                        Duration.parse(v.path("contentDetails").path("duration").asString("PT0S"))));
        // Shorts têm até 3 minutos; transmissão marcada ou ao vivo vem com duração zero.
        return uploads.stream()
                .filter(v -> durations.getOrDefault(v.id(), Duration.ZERO).compareTo(Duration.ofMinutes(3)) > 0)
                .toList();
    }

    private List<JsonNode> items(String uri, Object... variables) {
        JsonNode body = http.get().uri(uri, variables).retrieve().body(JsonNode.class);
        return body == null ? List.of() : StreamSupport.stream(body.path("items").spliterator(), false).toList();
    }
}
