-- TrustAuth | Phase 5 Admin Login Fix
-- Add password_hash column for admin/super_admin password-based login (Oracle)
-- Oracle does not support IF NOT EXISTS; use a PL/SQL block to guard idempotency
DECLARE
  v_count NUMBER;
BEGIN
  SELECT COUNT(*) INTO v_count
  FROM user_tab_columns
  WHERE table_name = 'USERS' AND column_name = 'PASSWORD_HASH';
  IF v_count = 0 THEN
    EXECUTE IMMEDIATE 'ALTER TABLE users ADD (password_hash VARCHAR2(72))';
  END IF;
END;
/
