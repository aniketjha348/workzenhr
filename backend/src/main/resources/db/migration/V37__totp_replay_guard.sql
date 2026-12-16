-- ============================================================================
-- V37: TOTP replay protection (RFC 6238 §5.2).
--
-- A verified one-time code must not be accepted twice, even inside the ±1
-- time-step window used for clock skew. The last accepted step is persisted
-- per tenant account; login / MFA-confirm reject any step at or below it.
--
-- Nullable: existing accounts have no accepted code yet, and re-enrolment or
-- MFA disable clears the value (new secret = new replay window). No backfill
-- is possible or needed.
-- ============================================================================

ALTER TABLE tenant_user ADD COLUMN IF NOT EXISTS totp_last_step bigint;
