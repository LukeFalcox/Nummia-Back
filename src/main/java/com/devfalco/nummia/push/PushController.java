package com.devfalco.nummia.push;

import com.devfalco.nummia.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@Tag(name = "Notificações no aparelho", description = "Web Push: celular e computador")
@RestController
@RequestMapping("/api/push")
@RequiredArgsConstructor
public class PushController {

    private final PushService service;
    private final CurrentUser currentUser;

    public record SubscribeRequest(@NotBlank @Size(max = 1000) String endpoint,
                                   @NotBlank @Size(max = 120) String p256dh,
                                   @NotBlank @Size(max = 40) String auth) {
    }

    public record UnsubscribeRequest(@NotBlank @Size(max = 1000) String endpoint) {
    }

    @Operation(summary = "Chave pública para registrar o aparelho no navegador")
    @GetMapping("/key")
    public Map<String, String> key() {
        return Map.of("publicKey", service.publicKey());
    }

    @PostMapping("/subscriptions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void subscribe(@Valid @RequestBody SubscribeRequest req) {
        service.subscribe(currentUser.id(), req.endpoint(), req.p256dh(), req.auth());
    }

    @PostMapping("/subscriptions/remove")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unsubscribe(@Valid @RequestBody UnsubscribeRequest req) {
        service.unsubscribe(currentUser.id(), req.endpoint());
    }

    @Operation(summary = "Envia um aviso de teste aos aparelhos do usuário")
    @PostMapping("/test")
    public Map<String, Integer> test() {
        return Map.of("sent", service.sendTest(currentUser.id()));
    }
}
