INSERT IGNORE INTO policy_rules (id, operation, risk_level, decision, priority, enabled)
VALUES
    (UUID(), 'LOGIN', 'CRITICAL', 'BLOCK', 4, true);
