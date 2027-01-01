-- Diário de aportes: quanto a pessoa pretende investir em cada mês, a divisão que ela escolheu,
-- a taxa que ela espera e o que investiu de verdade.
CREATE TABLE contribution_plans (
    id           UUID PRIMARY KEY,
    user_id      UUID           NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    plan_month   DATE           NOT NULL,
    total_amount NUMERIC(15, 2) NOT NULL,
    note         VARCHAR(500),
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_contribution_plans_month UNIQUE (user_id, plan_month)
);

CREATE TABLE contribution_plan_items (
    plan_id         UUID           NOT NULL REFERENCES contribution_plans (id) ON DELETE CASCADE,
    item_position   INTEGER        NOT NULL,
    name            VARCHAR(80)    NOT NULL,
    amount          NUMERIC(15, 2) NOT NULL,
    annual_rate     NUMERIC(5, 2),
    invested_amount NUMERIC(15, 2),
    PRIMARY KEY (plan_id, item_position)
);
