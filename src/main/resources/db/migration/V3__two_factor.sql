-- Verificação em duas etapas (TOTP, app autenticador).
-- O segredo TOTP fica criptografado (AES-GCM); enquanto two_factor_enabled = false e o
-- segredo existe, a ativação está pendente (QR code gerado, aguardando o primeiro código).
ALTER TABLE users ADD COLUMN two_factor_enabled BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE users ADD COLUMN two_factor_secret VARCHAR(255);
ALTER TABLE users ADD COLUMN two_factor_enabled_at TIMESTAMP WITH TIME ZONE;
-- Último intervalo de 30 s aceito: impede reutilizar o mesmo código.
ALTER TABLE users ADD COLUMN two_factor_last_step BIGINT;

-- Códigos de recuperação de uso único (só o hash SHA-256 é guardado).
CREATE TABLE two_factor_recovery_codes (
    id          UUID PRIMARY KEY,
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    code_hash   VARCHAR(64) NOT NULL,
    used_at     TIMESTAMP WITH TIME ZONE,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_two_factor_recovery_codes_user ON two_factor_recovery_codes (user_id);
