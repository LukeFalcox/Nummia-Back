package com.devfalco.nummia.investment.dto;

import java.util.UUID;

/** @param connectionId conexão a reconectar (null = conectar uma instituição nova) */
public record ConnectTokenRequest(UUID connectionId) {
}
