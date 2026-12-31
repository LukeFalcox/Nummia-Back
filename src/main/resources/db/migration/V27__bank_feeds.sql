-- Extrato automático: contas e cartões que uma conexão do Open Finance oferece. account_id preenchido
-- = os lançamentos caem nessa conta do Nummia todo dia; nulo = só aparece na lista.
CREATE TABLE bank_feeds (
    id              UUID PRIMARY KEY,
    user_id         UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    connection_id   UUID         NOT NULL REFERENCES open_finance_connections (id) ON DELETE CASCADE,
    external_id     VARCHAR(64)  NOT NULL,
    kind            VARCHAR(10)  NOT NULL,
    name            VARCHAR(120) NOT NULL,
    number          VARCHAR(40),
    balance         NUMERIC(15, 2),
    account_id      UUID REFERENCES accounts (id) ON DELETE SET NULL,
    start_date      DATE,
    last_synced_at  TIMESTAMP WITH TIME ZONE,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_bank_feeds_external UNIQUE (connection_id, external_id)
);
CREATE INDEX idx_bank_feeds_user ON bank_feeds (user_id);
CREATE INDEX idx_bank_feeds_account ON bank_feeds (account_id);

-- O que já foi lido do banco. Garante que cada lançamento entra uma vez só, mesmo que a pessoa o
-- edite ou apague depois (transaction_id nulo = apagado no Nummia: não volta).
CREATE TABLE bank_feed_entries (
    id                    UUID PRIMARY KEY,
    feed_id               UUID           NOT NULL REFERENCES bank_feeds (id) ON DELETE CASCADE,
    external_id           VARCHAR(64)    NOT NULL,
    transaction_id        UUID REFERENCES transactions (id) ON DELETE SET NULL,
    entry_date            DATE           NOT NULL,
    amount                NUMERIC(15, 2) NOT NULL,
    pending               BOOLEAN        NOT NULL,
    origin                VARCHAR(10)    NOT NULL,
    previous_category_id  UUID REFERENCES categories (id) ON DELETE SET NULL,
    created_at            TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at            TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_bank_feed_entries_external UNIQUE (feed_id, external_id)
);
CREATE INDEX idx_bank_feed_entries_transaction ON bank_feed_entries (transaction_id);
