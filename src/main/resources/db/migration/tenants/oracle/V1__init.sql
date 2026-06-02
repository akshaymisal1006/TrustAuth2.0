-- TrustAuth Schema Initialization (Oracle 23c)
-- All 7 tables for the modular monolith

CREATE TABLE users (
    id              RAW(16) DEFAULT SYS_GUID() PRIMARY KEY,
    username        VARCHAR2(100) NOT NULL UNIQUE,
    email           VARCHAR2(255) NOT NULL UNIQUE,
    status          VARCHAR2(20) DEFAULT 'ACTIVE' NOT NULL,
    failed_attempts NUMBER(10) DEFAULT 0 NOT NULL,
    locked_until    TIMESTAMP WITH TIME ZONE,
    created_at      TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at      TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE TABLE fido2_credentials (
    id              RAW(16) DEFAULT SYS_GUID() PRIMARY KEY,
    user_id         RAW(16) NOT NULL,
    credential_id   BLOB NOT NULL,
    public_key      CLOB NOT NULL,
    sign_count      NUMBER(19) DEFAULT 0 NOT NULL,
    aaguid          VARCHAR2(36),
    is_revoked      NUMBER(1) DEFAULT 0 NOT NULL,
    created_at      TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at      TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT fk_fido2_user FOREIGN KEY (user_id) REFERENCES users(id)
);

CREATE TABLE refresh_tokens (
    id              RAW(16) DEFAULT SYS_GUID() PRIMARY KEY,
    user_id         RAW(16) NOT NULL,
    token_hash      VARCHAR2(64) NOT NULL UNIQUE,
    expires_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    revoked         NUMBER(1) DEFAULT 0 NOT NULL,
    rotated_at      TIMESTAMP WITH TIME ZONE,
    created_at      TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at      TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT fk_refresh_user FOREIGN KEY (user_id) REFERENCES users(id)
);

CREATE TABLE login_history (
    id                  RAW(16) DEFAULT SYS_GUID() PRIMARY KEY,
    user_id             RAW(16) NOT NULL,
    ip_address          VARCHAR2(45),
    device_fingerprint  VARCHAR2(64),
    risk_score          NUMBER(10),
    risk_level          VARCHAR2(10),
    success             NUMBER(1) NOT NULL,
    created_at          TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at          TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT fk_login_user FOREIGN KEY (user_id) REFERENCES users(id)
);

CREATE TABLE policy_rules (
    id              RAW(16) DEFAULT SYS_GUID() PRIMARY KEY,
    operation       VARCHAR2(50) NOT NULL,
    risk_level      VARCHAR2(10) NOT NULL,
    decision        VARCHAR2(10) NOT NULL,
    priority        NUMBER(10) NOT NULL,
    enabled         NUMBER(1) DEFAULT 1 NOT NULL,
    created_at      TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at      TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE TABLE audit_events (
    id              RAW(16) DEFAULT SYS_GUID() PRIMARY KEY,
    event_type      VARCHAR2(50) NOT NULL,
    user_id         RAW(16),
    correlation_id  VARCHAR2(64),
    ip_address      VARCHAR2(45),
    tenant_id       VARCHAR2(64) NOT NULL,
    payload         JSON,
    created_at      TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE TABLE totp_secrets (
    id                  RAW(16) DEFAULT SYS_GUID() PRIMARY KEY,
    user_id             RAW(16) NOT NULL UNIQUE,
    encrypted_secret    CLOB NOT NULL,
    enabled             NUMBER(1) DEFAULT 0 NOT NULL,
    verified_at         TIMESTAMP WITH TIME ZONE,
    created_at          TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at          TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT fk_totp_user FOREIGN KEY (user_id) REFERENCES users(id)
);

-- Indexes
CREATE INDEX idx_fido2_user_id ON fido2_credentials(user_id);
CREATE INDEX idx_refresh_user_id ON refresh_tokens(user_id);
CREATE INDEX idx_login_history_user_id ON login_history(user_id);
CREATE INDEX idx_login_history_created ON login_history(created_at);
CREATE INDEX idx_audit_correlation ON audit_events(correlation_id);
CREATE INDEX idx_audit_user_id ON audit_events(user_id);
CREATE INDEX idx_audit_created ON audit_events(created_at);
