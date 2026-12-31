-- Dados públicos de fundos imobiliários e empresas (CVM), por código de negociação.
CREATE TABLE asset_fundamentals (
    id             UUID PRIMARY KEY,
    ticker         VARCHAR(12) NOT NULL,
    kind           VARCHAR(10) NOT NULL,
    reference_date DATE        NOT NULL,
    data           TEXT        NOT NULL,
    checked_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_asset_fundamentals_ticker UNIQUE (ticker)
);
