package com.devfalco.nummia.auth.dto;

/**
 * Senha correta, falta o código do app autenticador.
 *
 * @param twoFactorRequired sempre {@code true}
 * @param challengeToken    enviar junto com o código em POST /api/auth/login/2fa
 * @param expiresIn         segundos até o desafio expirar
 */
public record TwoFactorChallengeResponse(boolean twoFactorRequired, String challengeToken, long expiresIn)
        implements LoginResponse {
}
