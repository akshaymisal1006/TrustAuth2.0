-- Seed default policy rules (MySQL)
INSERT INTO policy_rules (id, operation, risk_level, decision, priority) VALUES
  (UUID(), 'LOGIN', 'LOW', 'ALLOW', 1),
  (UUID(), 'LOGIN', 'MEDIUM', 'STEP_UP', 2),
  (UUID(), 'LOGIN', 'HIGH', 'STEP_UP', 3),
  (UUID(), 'LOGIN', 'CRITICAL', 'BLOCK', 4);
