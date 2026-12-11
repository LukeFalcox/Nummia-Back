-- Compras parceladas: cada parcela é uma movimentação; as parcelas da mesma compra
-- compartilham installment_group e guardam o número da parcela e o total de parcelas.
ALTER TABLE transactions ADD COLUMN installment_group UUID;
ALTER TABLE transactions ADD COLUMN installment_number INTEGER;
ALTER TABLE transactions ADD COLUMN installment_total INTEGER;
CREATE INDEX idx_transactions_installment_group ON transactions (installment_group);

-- Fatura do cartão: dia do fechamento e dia do vencimento (1 a 31).
ALTER TABLE accounts ADD COLUMN closing_day INTEGER;
ALTER TABLE accounts ADD COLUMN due_day INTEGER;
