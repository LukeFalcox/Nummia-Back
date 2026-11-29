package com.devfalco.nummia.common.exception;

import java.time.Duration;

/** Limite de tentativas ou de requisições excedido (HTTP 429, com cabeçalho Retry-After). */
public class TooManyRequestsException extends RuntimeException {

    private final Duration retryAfter;

    public TooManyRequestsException(String message, Duration retryAfter) {
        super(message);
        this.retryAfter = retryAfter;
    }

    public Duration getRetryAfter() {
        return retryAfter;
    }

    /** Segundos para o cabeçalho Retry-After (mínimo 1). */
    public long retryAfterSeconds() {
        return Math.max(1, (retryAfter.toMillis() + 999) / 1000);
    }

    /** Mensagem amigável: "Tente novamente em X minutos/segundos." */
    public static String waitMessage(String prefix, Duration retryAfter) {
        long seconds = Math.max(1, (retryAfter.toMillis() + 999) / 1000);
        String wait = seconds >= 60
                ? (seconds + 59) / 60 + ((seconds + 59) / 60 == 1 ? " minuto" : " minutos")
                : seconds + (seconds == 1 ? " segundo" : " segundos");
        return prefix + " Tente novamente em " + wait + ".";
    }
}
