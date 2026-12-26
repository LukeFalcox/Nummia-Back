package com.devfalco.nummia.push;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/** Entrega uma notificação já cifrada ao serviço de push do navegador. */
@Slf4j
@Component
public class PushClient {

    /** Aparelho desligado: o serviço guarda o aviso por um dia. Depois disso ele já não ajuda. */
    private static final Duration TTL = Duration.ofDays(1);

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            // O endereço vem do navegador da pessoa: não seguir para outro lugar.
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public enum Result { SENT, GONE, FAILED }

    public Result send(URI endpoint, String authorization, byte[] body) {
        HttpRequest request = HttpRequest.newBuilder(endpoint)
                .timeout(Duration.ofSeconds(10))
                .header("Authorization", authorization)
                .header("Content-Encoding", "aes128gcm")
                .header("Content-Type", "application/octet-stream")
                .header("TTL", String.valueOf(TTL.toSeconds()))
                .header("Urgency", "normal")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        try {
            int status = http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status >= 200 && status < 300) return Result.SENT;
            // O aparelho desinstalou o app, limpou os dados ou retirou a permissão.
            if (status == 404 || status == 410) return Result.GONE;
            log.warn("O serviço de push {} recusou uma notificação: HTTP {}", endpoint.getHost(), status);
        } catch (IOException e) {
            log.warn("Falha ao enviar notificação para {}: {}", endpoint.getHost(), e.getClass().getSimpleName());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return Result.FAILED;
    }
}
