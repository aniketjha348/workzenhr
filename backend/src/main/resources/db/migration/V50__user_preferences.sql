-- Per-user account preferences (issue #49).
--
-- One TEXT column holding a small JSON object of allow-listed preferences
-- (currently {"theme":"light|dark|system"}), mirroring the existing
-- NotificationPreference.prefs pattern: the API validates keys/values, the
-- column is opaque text, and new preference keys extend the allow-list in
-- code without another migration.
--
-- Tenant users only: the platform console has no account/preferences surface.

ALTER TABLE tenant_user ADD COLUMN IF NOT EXISTS preferences text;
