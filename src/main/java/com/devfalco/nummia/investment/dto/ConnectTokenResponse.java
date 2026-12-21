package com.devfalco.nummia.investment.dto;

/** @param updateItemId item a abrir no modo de atualização do widget (null = conexão nova) */
public record ConnectTokenResponse(String accessToken, String updateItemId, boolean includeSandbox) {
}
