-- Pesquisa "por que você usa o Nummia": uma resposta (ou dispensa) por usuário.
-- reasons guarda os códigos escolhidos separados por vírgula (ex.: ORGANIZAR,DIVIDAS).
CREATE TABLE usage_surveys (
    id           UUID PRIMARY KEY,
    user_id      UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    reasons      VARCHAR(200),
    other_reason VARCHAR(200),
    missing      VARCHAR(500),
    dismissed    BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_usage_surveys_user UNIQUE (user_id)
);
