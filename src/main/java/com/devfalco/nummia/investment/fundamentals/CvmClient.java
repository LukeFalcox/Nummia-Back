package com.devfalco.nummia.investment.fundamentals;

import com.devfalco.nummia.config.NummiaProperties;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Baixa os arquivos do Portal de Dados Abertos da CVM (grátis, sem chave, licença ODbL). */
@Component
public class CvmClient {

    private static final int TIMEOUT_MINUTES = 5;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20))
            .followRedirects(HttpClient.Redirect.NORMAL).build();
    private final String baseUrl;

    public CvmClient(NummiaProperties properties) {
        this.baseUrl = properties.fundamentals().cvmUrl();
    }

    /** Salva o arquivo em {@code folder}. Vazio se ele ainda não existe (ex.: ano que acabou de começar). */
    public Optional<Path> download(String path, Path folder) throws IOException {
        Path target = folder.resolve(path.substring(path.lastIndexOf('/') + 1));
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + path)).GET().build();
        CompletableFuture<Integer> call = http.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream())
                .thenApplyAsync(response -> save(response, target));
        try {
            int status = call.get(TIMEOUT_MINUTES, TimeUnit.MINUTES);
            if (status == 404) return Optional.empty();
            if (status != 200) throw new IOException("a CVM respondeu HTTP " + status + " para " + path);
            return Optional.of(target);
        } catch (TimeoutException e) {
            call.cancel(true);
            throw new IOException("a CVM demorou demais para enviar " + path, e);
        } catch (ExecutionException e) {
            throw new IOException("falha ao baixar " + path + ": " + e.getCause(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrompido", e);
        }
    }

    private static int save(HttpResponse<InputStream> response, Path target) {
        try (InputStream body = response.body()) {
            if (response.statusCode() == 200) Files.copy(body, target, StandardCopyOption.REPLACE_EXISTING);
            return response.statusCode();
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
