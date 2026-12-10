-- Origem do cadastro (primeiro acesso ao site), para saber quais canais trazem usuários.
ALTER TABLE users ADD COLUMN signup_source   VARCHAR(100);
ALTER TABLE users ADD COLUMN signup_medium   VARCHAR(100);
ALTER TABLE users ADD COLUMN signup_campaign VARCHAR(100);
ALTER TABLE users ADD COLUMN signup_content  VARCHAR(100);
ALTER TABLE users ADD COLUMN signup_referrer VARCHAR(100);
