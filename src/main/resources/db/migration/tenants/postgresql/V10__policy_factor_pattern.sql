ALTER TABLE policy_rules
    ADD COLUMN IF NOT EXISTS factor_pattern VARCHAR(200);
