-- Teste grátis do Premium, sem cartão: último dia do teste (NULL = sem teste).
-- Depois dessa data a pessoa volta sozinha para o Grátis; nada é apagado.
ALTER TABLE users ADD COLUMN premium_trial_ends_on DATE;

-- Quem já tinha conta ganha 14 dias a partir desta migração. Ficam de fora quem tem o
-- Premium vitalício (assinatura manual, sem data para acabar) e quem está na conta
-- família dessa pessoa, que já usa o Premium dela.
UPDATE users
SET premium_trial_ends_on = CAST(CURRENT_TIMESTAMP AT TIME ZONE 'America/Sao_Paulo' AS DATE) + 14
WHERE id NOT IN (
        SELECT s.user_id FROM subscriptions s WHERE s.current_period_end >= DATE '9000-01-01')
  AND id NOT IN (
        SELECT m.member_id FROM household_members m
        JOIN subscriptions s ON s.user_id = m.owner_id
        WHERE s.current_period_end >= DATE '9000-01-01');
