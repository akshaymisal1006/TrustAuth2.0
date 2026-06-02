CREATE TABLE IF NOT EXISTS tenant_sso_configs (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id      VARCHAR(64) NOT NULL,
    provider       VARCHAR(50) NOT NULL,
    client_id      VARCHAR(255) NOT NULL,
    client_secret  VARCHAR(500) NOT NULL,
    issuer_uri     VARCHAR(500),
    enabled        BOOLEAN NOT NULL DEFAULT TRUE,
    enforced       BOOLEAN NOT NULL DEFAULT FALSE,
    allowed_domains VARCHAR(500),
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (tenant_id, provider)
);
