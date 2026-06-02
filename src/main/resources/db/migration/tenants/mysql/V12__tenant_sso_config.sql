CREATE TABLE IF NOT EXISTS tenant_sso_configs (
    id             VARCHAR(36) PRIMARY KEY,
    tenant_id      VARCHAR(64) NOT NULL,
    provider       VARCHAR(50) NOT NULL,
    client_id      VARCHAR(255) NOT NULL,
    client_secret  VARCHAR(500) NOT NULL,
    issuer_uri     VARCHAR(500),
    enabled        BOOLEAN NOT NULL DEFAULT TRUE,
    enforced       BOOLEAN NOT NULL DEFAULT FALSE,
    allowed_domains VARCHAR(500),
    created_at     DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at     DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uq_tenant_provider (tenant_id, provider)
);
