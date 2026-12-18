-- SEC-02 / competitors parity: optional email OTP as a second sign-in factor.
--
-- One challenge per user row, hashed at rest (SHA-256), short-lived and
-- attempt-capped. Cleared on success or when the attempt budget is spent.
-- Default behaviour is unchanged: the platform setting `emailOtpLogin` is
-- absent/false, so no code is ever issued unless an admin enables it.
ALTER TABLE tenant_user ADD COLUMN IF NOT EXISTS login_otp_hash varchar(64);
ALTER TABLE tenant_user ADD COLUMN IF NOT EXISTS login_otp_expires_at timestamp(6);
ALTER TABLE tenant_user ADD COLUMN IF NOT EXISTS login_otp_attempts integer NOT NULL DEFAULT 0;
ALTER TABLE tenant_user ADD COLUMN IF NOT EXISTS login_otp_sent_at timestamp(6);
