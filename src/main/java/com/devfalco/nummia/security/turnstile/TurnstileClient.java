package com.devfalco.nummia.security.turnstile;

import com.devfalco.nummia.config.NummiaProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;

/**
 * Valida tokens do Cloudflare Turnstile na API siteverify.
 *
 * @see <a href="https://developers.cloudflare.com/turnstile/get-started/server-side-validation/">Validação no servidor</a>
 */
@Slf4j
@Component
public class TurnstileClient {

    static final String VERIFY_URL = "https://challenges.cloudflare.com/turnstile/v0/siteverify";

    /** Resultado da validação. {@code unavailable} = não foi possível falar com a Cloudflare. */
    public enum Result { VALID, INVALID, UNAVAILABLE }

    record SiteverifyResponse(boolean success, @JsonProperty("error-codes") List<String> errorCodes) {
    }

    private final RestClient restClient;
    private final String secretKey;

    public TurnstileClient(NummiaProperties properties, RestClient.Builder builder) {
        this.secretKey = properties.turnstile().secretKey();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.restClient = builder.requestFactory(factory).build();
    }

    public Result verify(String token, String remoteIp) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("secret", secretKey);
        form.add("response", token);
        if (remoteIp != null) {
            form.add("remoteip", remoteIp);
        }
        try {
            SiteverifyResponse body = restClient.post()
                    .uri(VERIFY_URL)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(SiteverifyResponse.class);
            if (body != null && body.success()) {
                return Result.VALID;
            }
            log.info("Token Turnstile recusado: {}", body == null ? "sem resposta" : body.errorCodes());
            return Result.INVALID;
        } catch (Exception e) {
            log.warn("Não foi possível validar o Turnstile na Cloudflare: {}", e.getMessage());
            return Result.UNAVAILABLE;
        }
    }
}
