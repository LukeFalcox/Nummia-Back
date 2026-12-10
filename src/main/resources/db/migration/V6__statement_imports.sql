-- Importações de extrato por mês (o plano Grátis tem limite mensal).
ALTER TABLE assistant_usage ADD COLUMN imports INTEGER NOT NULL DEFAULT 0;
