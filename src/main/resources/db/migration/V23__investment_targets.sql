-- Divisão da carteira escolhida pela própria pessoa (ex.: 50% renda fixa, 30% FIIs, 20% ações).
-- O assistente usa para calcular onde um aporte deixa a carteira mais perto dessa divisão.
CREATE TABLE investment_targets (
    id          UUID PRIMARY KEY,
    user_id     UUID          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    asset_class VARCHAR(20)   NOT NULL,
    percent     NUMERIC(5, 2) NOT NULL,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ck_investment_targets_percent CHECK (percent > 0 AND percent <= 100),
    CONSTRAINT uk_investment_targets_class UNIQUE (user_id, asset_class)
);
