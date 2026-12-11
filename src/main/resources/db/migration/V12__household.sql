-- Conta família/casal: membros que usam os dados (contas, movimentações, metas...) do dono.
CREATE TABLE household_members (
    id          UUID PRIMARY KEY,
    owner_id    UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    member_id   UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_household_members_member UNIQUE (member_id)
);
CREATE INDEX idx_household_members_owner ON household_members (owner_id);

-- Convites: só o hash do token é guardado.
CREATE TABLE household_invites (
    id          UUID PRIMARY KEY,
    owner_id    UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    email       VARCHAR(160) NOT NULL,
    token_hash  VARCHAR(64)  NOT NULL UNIQUE,
    expires_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    accepted_at TIMESTAMP WITH TIME ZONE,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_household_invites_owner ON household_invites (owner_id);

-- Quem lançou a movimentação (útil quando mais de uma pessoa usa a mesma conta).
ALTER TABLE transactions ADD COLUMN created_by UUID REFERENCES users (id) ON DELETE SET NULL;
