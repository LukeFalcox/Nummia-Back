package com.devfalco.nummia.twofactor;

import com.devfalco.nummia.security.CurrentUser;
import com.devfalco.nummia.twofactor.dto.DisableTwoFactorRequest;
import com.devfalco.nummia.twofactor.dto.RecoveryCodesResponse;
import com.devfalco.nummia.twofactor.dto.TwoFactorCodeRequest;
import com.devfalco.nummia.twofactor.dto.TwoFactorSetupResponse;
import com.devfalco.nummia.twofactor.dto.TwoFactorStatusResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Verificação em duas etapas", description = "Ativação da 2FA com app autenticador (TOTP)")
@RestController
@RequestMapping("/api/users/me/2fa")
@RequiredArgsConstructor
public class TwoFactorController {

    private final TwoFactorService service;
    private final CurrentUser currentUser;

    @Operation(summary = "Situação da verificação em duas etapas")
    @GetMapping
    public TwoFactorStatusResponse status() {
        return service.status(currentUser.id());
    }

    @Operation(summary = "Gera o segredo e o QR code (a 2FA só é ativada após confirmar um código)")
    @PostMapping("/setup")
    public TwoFactorSetupResponse setup() {
        return service.setup(currentUser.id());
    }

    @Operation(summary = "Ativa a 2FA com o primeiro código do app e devolve os códigos de recuperação")
    @PostMapping("/enable")
    public RecoveryCodesResponse enable(@Valid @RequestBody TwoFactorCodeRequest request) {
        return service.enable(currentUser.id(), request.code());
    }

    @Operation(summary = "Desativa a 2FA (exige senha e código do app ou de recuperação)")
    @PostMapping("/disable")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void disable(@Valid @RequestBody DisableTwoFactorRequest request) {
        service.disable(currentUser.id(), request.password(), request.code());
    }

    @Operation(summary = "Gera novos códigos de recuperação (exige código do app)")
    @PostMapping("/recovery-codes")
    public RecoveryCodesResponse regenerateRecoveryCodes(@Valid @RequestBody TwoFactorCodeRequest request) {
        return service.regenerateRecoveryCodes(currentUser.id(), request.code());
    }
}
