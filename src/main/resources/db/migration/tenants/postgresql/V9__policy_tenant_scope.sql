ALTER TABLE policy_rules
    ADD COLUMN IF NOT EXISTS tenant_id VARCHAR(64);

CREATE INDEX IF NOT EXISTS idx_policy_rules_tenant
    ON policy_rules (tenant_id, operation, risk_level);
