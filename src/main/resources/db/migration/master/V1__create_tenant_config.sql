CREATE TABLE tenant_config (
    tenant_id       VARCHAR(64) PRIMARY KEY,
    db_url          VARCHAR(512) NOT NULL,
    db_username     VARCHAR(128) NOT NULL,
    db_password     VARCHAR(512) NOT NULL,
    db_driver       VARCHAR(128) NOT NULL DEFAULT 'org.postgresql.Driver',
    db_dialect      VARCHAR(128) NOT NULL DEFAULT 'org.hibernate.dialect.PostgreSQLDialect',
    status          VARCHAR(20)  NOT NULL DEFAULT 'PROVISIONING',
    rp_id           VARCHAR(253) NOT NULL,
    rp_name         VARCHAR(128) NOT NULL,
    rp_origins      TEXT         NOT NULL DEFAULT '[]',
    max_pool_size   INTEGER      NOT NULL DEFAULT 5,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_status CHECK (status IN ('PROVISIONING','ACTIVE','SUSPENDED','DEPROVISIONING'))
);

CREATE INDEX idx_tenant_config_status ON tenant_config(status);
