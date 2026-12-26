-- Dinheiro que só mudou de lugar (aplicação, resgate, transferência para uma conta da própria
-- pessoa): fica no extrato e no saldo da conta, mas não conta como receita nem despesa.
-- NULL = ainda não se sabe; FALSE = a pessoa disse que é receita ou despesa de verdade.
ALTER TABLE transactions ADD COLUMN own_money BOOLEAN;
