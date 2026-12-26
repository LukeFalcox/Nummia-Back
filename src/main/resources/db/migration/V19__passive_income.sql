-- Movimentação da B3 (compras, vendas, eventos e proventos): base do preço médio e da renda passiva.
-- Não entra no saldo da carteira, que continua vindo da planilha de Posição.
CREATE TABLE investment_movements (
    id          UUID PRIMARY KEY,
    user_id     UUID           NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    date        DATE           NOT NULL,
    credit      BOOLEAN        NOT NULL,
    kind        VARCHAR(80)    NOT NULL,
    product     VARCHAR(200)   NOT NULL,
    ticker      VARCHAR(12),
    quantity    NUMERIC(20, 8),
    unit_price  NUMERIC(20, 8),
    amount      NUMERIC(15, 2),
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at  TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_investment_movements_user_date ON investment_movements (user_id, date);

-- Meta que acompanha a carteira de Investimentos, com alvo opcional de renda passiva por mês.
ALTER TABLE goals ADD COLUMN linked_to_investments BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE goals ADD COLUMN passive_income_target NUMERIC(15, 2);
