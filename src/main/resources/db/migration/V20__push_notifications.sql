-- Notificações no celular e no computador (Web Push): aparelhos que aceitaram receber.
CREATE TABLE push_subscriptions (
    id          UUID PRIMARY KEY,
    user_id     UUID          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    -- Endereço do aparelho no serviço de push do navegador e as chaves que cifram o conteúdo.
    endpoint    VARCHAR(1000) NOT NULL,
    p256dh      VARCHAR(120)  NOT NULL,
    auth        VARCHAR(40)   NOT NULL,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_push_subscriptions_endpoint UNIQUE (endpoint)
);
CREATE INDEX idx_push_subscriptions_user ON push_subscriptions (user_id);

-- Par de chaves que identifica o Nummia nos serviços de push, criado na primeira vez que alguém ativa.
CREATE TABLE push_keys (
    id            INTEGER PRIMARY KEY,
    encrypted_jwk VARCHAR(1000) NOT NULL,
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL
);
