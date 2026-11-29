package com.devfalco.nummia.auth;

import com.devfalco.nummia.auth.dto.AuthResponse;
import com.devfalco.nummia.auth.dto.ForgotPasswordRequest;
import com.devfalco.nummia.auth.dto.LoginRequest;
import com.devfalco.nummia.auth.dto.LoginResponse;
import com.devfalco.nummia.auth.dto.TwoFactorLoginRequest;
import com.devfalco.nummia.auth.dto.RefreshRequest;
import com.devfalco.nummia.auth.dto.RegisterRequest;
import com.devfalco.nummia.auth.dto.ResetPasswordRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Autenticação", description = "Cadastro, login e gerenciamento de tokens")
@SecurityRequirements
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService service;
    private final PasswordResetService passwordReset;

    @Operation(summary = "Cadastra um novo usuário e retorna os tokens de acesso")
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse register(@Valid @RequestBody RegisterRequest request) {
        return service.register(request);
    }

    @Operation(summary = "Autentica com e-mail e senha",
            description = "Sem 2FA, devolve os tokens. Com 2FA, devolve {twoFactorRequired, challengeToken, "
                    + "expiresIn}; conclua em POST /api/auth/login/2fa.")
    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        return service.login(request);
    }

    @Operation(summary = "Segunda etapa do login: código do app autenticador ou de recuperação")
    @PostMapping("/login/2fa")
    public AuthResponse loginTwoFactor(@Valid @RequestBody TwoFactorLoginRequest request) {
        return service.completeTwoFactorLogin(request.challengeToken(), request.code());
    }

    @Operation(summary = "Gera um novo access token a partir do refresh token (com rotação)")
    @PostMapping("/refresh")
    public AuthResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return service.refresh(request.refreshToken());
    }

    @Operation(summary = "Revoga o refresh token informado")
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@Valid @RequestBody RefreshRequest request) {
        service.logout(request.refreshToken());
    }

    @Operation(summary = "Envia um link de redefinição de senha para o e-mail, se ele estiver cadastrado",
            description = "Sempre responde 204, exista ou não uma conta com o e-mail informado.")
    @PostMapping("/forgot-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        passwordReset.requestReset(request.email());
    }

    @Operation(summary = "Define uma nova senha usando o token recebido por e-mail",
            description = "O token é de uso único. Todas as sessões abertas do usuário são encerradas.")
    @PostMapping("/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        passwordReset.resetPassword(request.token(), request.newPassword());
    }
}
