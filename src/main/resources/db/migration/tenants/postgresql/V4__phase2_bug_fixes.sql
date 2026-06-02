-- TrustAuth Phase 2 Bug Fixes — Schema adjustments
-- Generated: 2026-05-13

-- BUG-16: Add replacement_token_hash to refresh_tokens for grace-window tracking
ALTER TABLE refresh_tokens ADD COLUMN replacement_token_hash VARCHAR(64);

-- BUG-19: correlation_id may contain non-UUID strings from MDC / headers
ALTER TABLE audit_events ALTER COLUMN correlation_id TYPE VARCHAR(64);

-- BUG-24: Composite index for RiskEngine countFailedAttemptsSince query
CREATE INDEX idx_login_history_user_created ON login_history(user_id, created_at);
