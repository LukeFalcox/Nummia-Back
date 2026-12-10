-- Recorrentes automáticas: a última movimentação de cada série recorrente guarda a data do
-- próximo lançamento (next_occurrence) e o dia do mês da série (recurrence_day).
ALTER TABLE transactions ADD COLUMN next_occurrence DATE;
ALTER TABLE transactions ADD COLUMN recurrence_day INTEGER;
CREATE INDEX idx_transactions_next_occurrence ON transactions (next_occurrence);
