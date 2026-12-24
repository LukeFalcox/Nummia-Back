package com.devfalco.nummia.whatsapp;

import com.devfalco.nummia.security.CurrentUser;
import com.devfalco.nummia.whatsapp.dto.DefaultAccountRequest;
import com.devfalco.nummia.whatsapp.dto.LinkCodeResponse;
import com.devfalco.nummia.whatsapp.dto.WhatsappStatusResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "WhatsApp", description = "Lançar gastos mandando mensagem")
@RestController
@RequestMapping("/api/whatsapp")
@RequiredArgsConstructor
public class WhatsappController {

    private final WhatsappLinkService service;
    private final CurrentUser currentUser;

    @Operation(summary = "Se o recurso está ligado e qual WhatsApp está conectado")
    @GetMapping
    public WhatsappStatusResponse status() {
        return service.status(currentUser.id());
    }

    @Operation(summary = "Gera o código (15 minutos) que a pessoa envia pelo WhatsApp para conectar")
    @PostMapping("/link-code")
    public LinkCodeResponse createCode() {
        return service.createCode(currentUser.id());
    }

    @Operation(summary = "Conta usada quando a mensagem não diz qual é")
    @PutMapping("/default-account")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setDefaultAccount(@RequestBody DefaultAccountRequest request) {
        service.setDefaultAccount(currentUser.id(), currentUser.dataOwnerId(), request.accountId());
    }

    @Operation(summary = "Desconecta o WhatsApp")
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void disconnect() {
        service.disconnect(currentUser.id());
    }
}
