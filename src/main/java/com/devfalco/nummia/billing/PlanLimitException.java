package com.devfalco.nummia.billing;

/** Limite do plano Grátis atingido (HTTP 402, com {@code code: PLAN_LIMIT_REACHED}). */
public class PlanLimitException extends RuntimeException {

    private final String limit;

    public PlanLimitException(String limit, String message) {
        super(message);
        this.limit = limit;
    }

    /** ACCOUNTS, GOALS, ASSISTANT_QUESTIONS, IMPORTS ou OPEN_FINANCE. */
    public String getLimit() {
        return limit;
    }
}
