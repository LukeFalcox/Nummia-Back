package com.devfalco.nummia.twofactor.dto;

import java.time.Instant;

public record TwoFactorStatusResponse(boolean enabled, Instant enabledAt, long recoveryCodesRemaining) {
}
