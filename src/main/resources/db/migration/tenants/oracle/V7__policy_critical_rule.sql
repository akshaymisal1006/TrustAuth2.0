INSERT INTO policy_rules (id, operation, risk_level, decision, priority, enabled)
SELECT SYS_GUID(), 'LOGIN', 'CRITICAL', 'BLOCK', 4, 1
FROM dual
WHERE NOT EXISTS (
    SELECT 1 FROM policy_rules WHERE operation='LOGIN' AND risk_level='CRITICAL'
);
