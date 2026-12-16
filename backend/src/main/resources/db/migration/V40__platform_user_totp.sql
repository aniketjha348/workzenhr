-- Platform-operator MFA (TOTP).
--
-- Tenant users have had TOTP since Wave AE (tenant_user.totp_*), but the
-- operator console — the highest-blast-radius accounts (SUPER_ADMIN can
-- create/suspend tenants and mint logins) — was password-only. These columns
-- mirror the tenant_user pair so the same enrolment/verification flow can be
-- used by both authorization domains.
--
-- totp_secret is base32 (RFC 4648) and null when not enrolled; totp_last_step
-- is the last accepted RFC 6238 counter (replay guard, RFC 6238 §5.2).

ALTER TABLE platform_user ADD COLUMN IF NOT EXISTS totp_secret varchar(255);
ALTER TABLE platform_user ADD COLUMN IF NOT EXISTS totp_enabled boolean NOT NULL DEFAULT false;
ALTER TABLE platform_user ADD COLUMN IF NOT EXISTS totp_last_step bigint;
