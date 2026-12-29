package com.devfalco.nummia.investment.news;

import com.devfalco.nummia.config.NummiaProperties;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class YoutubeClientTest {

    @Test
    void bringsTheUploadsWithoutShortsNorLiveStreams() throws Exception {
        List<String> requests = new CopyOnWriteArrayList<>();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            requests.add(exchange.getRequestURI() + " " + exchange.getRequestHeaders().getFirst("X-Goog-Api-Key"));
            String body = exchange.getRequestURI().getPath().equals("/playlistItems") ? """
                    {"items":[
                      {"snippet":{"title":"FIIs em 2027"},"contentDetails":{"videoId":"aaa","videoPublishedAt":"2026-12-28T10:00:00Z"}},
                      {"snippet":{"title":"Corte"},"contentDetails":{"videoId":"bbb","videoPublishedAt":"2026-12-28T09:00:00Z"}},
                      {"snippet":{"title":"Ao vivo"},"contentDetails":{"videoId":"ccc","videoPublishedAt":"2026-12-28T08:00:00Z"}},
                      {"snippet":{"title":"Private video"},"contentDetails":{"videoId":"ddd"}}]}""" : """
                    {"items":[{"id":"aaa","contentDetails":{"duration":"PT12M3S"}},
                      {"id":"bbb","contentDetails":{"duration":"PT58S"}},{"id":"ccc","contentDetails":{"duration":"P0D"}}]}""";
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        try {
            NummiaProperties properties = mock(NummiaProperties.class);
            when(properties.youtube()).thenReturn(new NummiaProperties.Youtube("chave",
                    "http://localhost:" + server.getAddress().getPort()));
            assertThat(new YoutubeClient(properties).latest(VideoChannel.INVESTIDOR_SARDINHA)).containsExactly(
                    new YoutubeClient.Video("aaa", VideoChannel.INVESTIDOR_SARDINHA, "FIIs em 2027",
                            Instant.parse("2026-12-28T10:00:00Z")));
        } finally {
            server.stop(0);
        }
        assertThat(requests).hasSize(2).allMatch(r -> r.endsWith(" chave"));
        assertThat(requests.getFirst()).contains("playlistId=UUM3vJxmuJJkk1r0yzFI9eZg");
    }
}
