-- Aporte automático nas metas: valor, dia do mês e a data do próximo aporte.
ALTER TABLE goals ADD COLUMN auto_amount NUMERIC(15, 2);
ALTER TABLE goals ADD COLUMN auto_day INTEGER;
ALTER TABLE goals ADD COLUMN next_auto_date DATE;
CREATE INDEX idx_goals_next_auto_date ON goals (next_auto_date);
