-- Assinaturas (plano Premium) cobradas pelo Asaas. Uma linha por usuário.
-- O usuário é Premium enquanto current_period_end >= hoje (pago até essa data).
CREATE TABLE subscriptions (
    id                        UUID PRIMARY KEY,
    user_id                   UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    provider                  VARCHAR(20)  NOT NULL,
    provider_customer_id      VARCHAR(100),
    provider_subscription_id  VARCHAR(100),
    billing_cycle             VARCHAR(10),
    status                    VARCHAR(20)  NOT NULL,
    current_period_end        DATE,
    pending_invoice_url       VARCHAR(500),
    canceled_at               TIMESTAMP WITH TIME ZONE,
    last_synced_at            TIMESTAMP WITH TIME ZONE,
    created_at                TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at                TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_subscriptions_user UNIQUE (user_id)
);
CREATE INDEX idx_subscriptions_provider_subscription ON subscriptions (provider_subscription_id);

-- Perguntas ao assistente por mês (limite do plano Grátis). Não depende do histórico de
-- mensagens, que o usuário pode apagar.
CREATE TABLE assistant_usage (
    user_id    UUID       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    usage_month VARCHAR(7) NOT NULL,
    questions  INTEGER    NOT NULL DEFAULT 0,
    PRIMARY KEY (user_id, usage_month)
);
