package com.devfalco.nummia.twofactor.dto;

/**
 * Dados para cadastrar a conta no app autenticador.
 *
 * @param secret     segredo em Base32, para digitar manualmente
 * @param otpauthUri URI {@code otpauth://} para gerar o QR code
 */
public record TwoFactorSetupResponse(String secret, String otpauthUri) {
}
