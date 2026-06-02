ALTER TABLE policy_rules ADD (tenant_id VARCHAR2(64));

CREATE INDEX idx_policy_rules_tenant
    ON policy_rules (tenant_id, operation, risk_level);
