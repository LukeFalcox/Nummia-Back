-- Aba de investimentos: conexões do Open Finance (Pluggy) e posições de investimento.
-- Uma conexão é um "item" da Pluggy: o consentimento do usuário numa instituição.
CREATE TABLE open_finance_connections (
    id              UUID PRIMARY KEY,
    user_id         UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    item_id         VARCHAR(64)  NOT NULL,
    institution     VARCHAR(120) NOT NULL,
    image_url       VARCHAR(500),
    primary_color   VARCHAR(7),
    status          VARCHAR(40)  NOT NULL,
    error_message   VARCHAR(500),
    last_synced_at  TIMESTAMP WITH TIME ZONE,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_open_finance_connections_item UNIQUE (item_id)
);
CREATE INDEX idx_open_finance_connections_user ON open_finance_connections (user_id);

-- Investimentos lançados à mão (source = MANUAL) ou trazidos do Open Finance (OPEN_FINANCE).
CREATE TABLE investments (
    id               UUID PRIMARY KEY,
    user_id          UUID           NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    connection_id    UUID REFERENCES open_finance_connections (id) ON DELETE CASCADE,
    external_id      VARCHAR(64),
    source           VARCHAR(20)    NOT NULL,
    name             VARCHAR(200)   NOT NULL,
    type             VARCHAR(30)    NOT NULL,
    subtype          VARCHAR(40),
    institution      VARCHAR(120),
    code             VARCHAR(40),
    balance          NUMERIC(15, 2) NOT NULL,
    invested_amount  NUMERIC(15, 2),
    quantity         NUMERIC(20, 8),
    annual_rate      NUMERIC(10, 4),
    rate_type        VARCHAR(20),
    due_date         DATE,
    note             VARCHAR(300),
    created_at       TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at       TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ck_investments_balance CHECK (balance >= 0),
    CONSTRAINT uk_investments_external UNIQUE (connection_id, external_id)
);
CREATE INDEX idx_investments_user ON investments (user_id);
