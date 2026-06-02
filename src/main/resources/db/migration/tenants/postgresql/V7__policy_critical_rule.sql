-- Add CRITICAL rule: priority 4, always BLOCK
INSERT INTO policy_rules (id, operation, risk_level, decision, priority, enabled)
VALUES
    (gen_random_uuid(), 'LOGIN', 'CRITICAL', 'BLOCK', 4, true)
ON CONFLICT DO NOTHING;
