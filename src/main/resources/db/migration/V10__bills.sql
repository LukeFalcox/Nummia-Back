-- Contas a pagar e a receber: lançamentos futuros com vencimento e situação (pendente/paga).
-- Ao pagar, vira uma movimentação (transaction_id). Contas mensais geram a próxima ao pagar.
CREATE TABLE bills (
    id              UUID PRIMARY KEY,
    user_id         UUID           NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    type            VARCHAR(20)    NOT NULL,
    description     VARCHAR(160)   NOT NULL,
    amount          NUMERIC(15, 2) NOT NULL,
    due_date        DATE           NOT NULL,
    account_id      UUID REFERENCES accounts (id) ON DELETE SET NULL,
    category_id     UUID REFERENCES categories (id) ON DELETE SET NULL,
    notes           VARCHAR(500),
    monthly         BOOLEAN        NOT NULL DEFAULT FALSE,
    recurrence_day  INTEGER,
    paid_at         DATE,
    transaction_id  UUID REFERENCES transactions (id) ON DELETE SET NULL,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ck_bills_amount CHECK (amount > 0),
    CONSTRAINT ck_bills_type CHECK (type IN ('INCOME', 'EXPENSE'))
);
CREATE INDEX idx_bills_user_due ON bills (user_id, due_date);
