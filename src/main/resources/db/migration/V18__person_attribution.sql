-- De quem é cada conta, conta a pagar e movimentação na conta família (NULL = da casa, dos dois).
-- Diferente de created_by, que é só quem lançou.
ALTER TABLE accounts ADD COLUMN person_id UUID REFERENCES users (id) ON DELETE SET NULL;
ALTER TABLE bills ADD COLUMN person_id UUID REFERENCES users (id) ON DELETE SET NULL;
ALTER TABLE transactions ADD COLUMN person_id UUID REFERENCES users (id) ON DELETE SET NULL;

-- O que já existe: movimentações ficam com quem lançou; o resto, com o dono dos dados.
UPDATE accounts SET person_id = user_id;
UPDATE bills SET person_id = user_id;
UPDATE transactions SET person_id = COALESCE(created_by, user_id);
