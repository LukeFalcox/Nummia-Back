-- Lançar gastos pelo WhatsApp: número conectado, mensagens já tratadas e respostas usadas no mês.
CREATE TABLE whatsapp_links (
    id                 UUID PRIMARY KEY,
    user_id            UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    -- Telefone (wa_id) e id da pessoa na Meta (BSUID). Quem usa nome de usuário pode vir sem telefone.
    phone              VARCHAR(20),
    meta_user_id       VARCHAR(150),
    code_hash          VARCHAR(64),
    code_expires_at    TIMESTAMP WITH TIME ZONE,
    default_account_id UUID         REFERENCES accounts (id) ON DELETE SET NULL,
    created_at         TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at         TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_whatsapp_links_user UNIQUE (user_id),
    CONSTRAINT uk_whatsapp_links_phone UNIQUE (phone),
    CONSTRAINT uk_whatsapp_links_meta_user UNIQUE (meta_user_id)
);
CREATE INDEX idx_whatsapp_links_code ON whatsapp_links (code_hash);

-- A Meta reenvia mensagens; o id evita lançar duas vezes. O texto da mensagem não é guardado.
CREATE TABLE whatsapp_messages (
    id              VARCHAR(200) PRIMARY KEY,
    user_id         UUID REFERENCES users (id) ON DELETE CASCADE,
    -- Lançamentos criados, separados por vírgula (para o "desfazer").
    transaction_ids VARCHAR(400),
    received_at     TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_whatsapp_messages_user ON whatsapp_messages (user_id, received_at);
CREATE INDEX idx_whatsapp_messages_received ON whatsapp_messages (received_at);

CREATE TABLE whatsapp_usage (
    usage_month VARCHAR(7)  NOT NULL,
    -- id do usuário ou, para número desconhecido, o hash do telefone.
    sender      VARCHAR(64) NOT NULL,
    replies     INTEGER     NOT NULL DEFAULT 0,
    PRIMARY KEY (usage_month, sender)
);
