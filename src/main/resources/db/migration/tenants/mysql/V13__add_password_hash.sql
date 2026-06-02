-- TrustAuth | Phase 5 Admin Login Fix
-- Add password_hash column for admin/super_admin password-based login (MySQL)
ALTER TABLE users ADD COLUMN IF NOT EXISTS password_hash VARCHAR(72);
