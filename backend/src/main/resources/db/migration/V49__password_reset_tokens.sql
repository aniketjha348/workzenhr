-- Self-service password reset (issue #32).
--
-- Tokens are generated client-side-invisible (256-bit URL-safe random), sent
-- only by email, and stored exclusively as SHA-256 hashes with a 30-minute
-- expiry. A successful reset clears the hash (single-use), rotates the
-- password hash and revokes every live session for that account.
--
-- Columns live on both authorization domains (tenant_user and platform_user)
-- mirroring the email-verification pair: there is no cross-domain token table
-- and the host-resolved tenant stays the scope for tenant rows (RLS + the
-- service's tenant-bound lookup).

ALTER TABLE tenant_user ADD COLUMN IF NOT EXISTS password_reset_token_hash varchar(255);
ALTER TABLE tenant_user ADD COLUMN IF NOT EXISTS password_reset_expires_at timestamp(6) with time zone;

ALTER TABLE platform_user ADD COLUMN IF NOT EXISTS password_reset_token_hash varchar(255);
ALTER TABLE platform_user ADD COLUMN IF NOT EXISTS password_reset_expires_at timestamp(6) with time zone;

CREATE INDEX IF NOT EXISTS idx_tenant_user_password_reset_token_hash
    ON tenant_user (password_reset_token_hash)
    WHERE password_reset_token_hash IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_platform_user_password_reset_token_hash
    ON platform_user (password_reset_token_hash)
    WHERE password_reset_token_hash IS NOT NULL;
