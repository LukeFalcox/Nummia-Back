package com.devfalco.nummia.auth.dto;

/**
 * Resposta do login: os tokens ({@link AuthResponse}) ou, se a conta tem verificação em duas
 * etapas, um desafio ({@link TwoFactorChallengeResponse}) a ser concluído em /api/auth/login/2fa.
 */
public sealed interface LoginResponse permits AuthResponse, TwoFactorChallengeResponse {
}
