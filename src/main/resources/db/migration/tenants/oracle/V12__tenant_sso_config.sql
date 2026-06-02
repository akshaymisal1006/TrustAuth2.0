CREATE TABLE tenant_sso_configs (
    id              RAW(16) DEFAULT SYS_GUID() PRIMARY KEY,
    tenant_id       VARCHAR2(64) NOT NULL,
    provider        VARCHAR2(50) NOT NULL,
    client_id       VARCHAR2(255) NOT NULL,
    client_secret   VARCHAR2(500) NOT NULL,
    issuer_uri      VARCHAR2(500),
    enabled         NUMBER(1) DEFAULT 1 NOT NULL,
    enforced        NUMBER(1) DEFAULT 0 NOT NULL,
    allowed_domains VARCHAR2(500),
    created_at      TIMESTAMP WITH TIME ZONE DEFAULT SYSTIMESTAMP NOT NULL,
    updated_at      TIMESTAMP WITH TIME ZONE DEFAULT SYSTIMESTAMP NOT NULL,
    CONSTRAINT uq_tenant_provider UNIQUE (tenant_id, provider)
);
