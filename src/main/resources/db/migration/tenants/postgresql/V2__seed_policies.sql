-- Seed default policy rules
INSERT INTO policy_rules (id, operation, risk_level, decision, priority, enabled) VALUES
    (gen_random_uuid(), 'LOGIN', 'LOW',    'ALLOW',   1, true),
    (gen_random_uuid(), 'LOGIN', 'MEDIUM', 'STEP_UP', 2, true),
    (gen_random_uuid(), 'LOGIN', 'HIGH',   'BLOCK',   3, true);
