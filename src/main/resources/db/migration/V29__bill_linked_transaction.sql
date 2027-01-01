-- Conta paga com uma movimentação que já existia (veio do extrato, por exemplo): desfazer o
-- pagamento só solta a movimentação, sem excluir.
ALTER TABLE bills ADD COLUMN transaction_linked BOOLEAN NOT NULL DEFAULT FALSE;
