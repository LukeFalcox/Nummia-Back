-- Notícias de investimentos: só título, veículo, data e link. O texto fica no site do veículo.
CREATE TABLE investment_news (
    id           UUID PRIMARY KEY,
    url          VARCHAR(1000) NOT NULL,
    title        VARCHAR(300)  NOT NULL,
    source       VARCHAR(80)   NOT NULL,
    topic        VARCHAR(20)   NOT NULL,
    published_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_investment_news_url UNIQUE (url)
);
CREATE INDEX idx_investment_news_published ON investment_news (published_at);

-- Aviso diário com as manchetes: só para quem ativar.
ALTER TABLE users ADD COLUMN news_alerts_enabled BOOLEAN DEFAULT FALSE NOT NULL;
