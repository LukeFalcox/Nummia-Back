-- Quando o token foi trocado por um novo (rotação). Permite aceitar por alguns segundos o token
-- recém-trocado, usado por outra aba ou por uma requisição cuja resposta se perdeu.
ALTER TABLE refresh_tokens ADD COLUMN rotated_at TIMESTAMP WITH TIME ZONE;
