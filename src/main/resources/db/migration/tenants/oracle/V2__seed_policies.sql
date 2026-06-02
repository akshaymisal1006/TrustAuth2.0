-- Seed default policy rules (Oracle)
INSERT INTO policy_rules (id, operation, risk_level, decision, priority, enabled) VALUES
    (SYS_GUID(), 'LOGIN', 'LOW', 'ALLOW', 1, 1),
    (SYS_GUID(), 'LOGIN', 'MEDIUM', 'STEP_UP', 2, 1),
    (SYS_GUID(), 'LOGIN', 'HIGH', 'BLOCK', 3, 1);
