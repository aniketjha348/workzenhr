-- =============================================================================
-- WorkZenHR -- V72: employee profile photo (avatar) storage metadata
-- =============================================================================
-- Additive only. Stores the tenant-prefixed ObjectStoragePort key, validated
-- MIME type (image/png, image/jpeg, image/webp), and last-updated timestamp.

alter table employee add column if not exists avatar_key varchar(512);
alter table employee add column if not exists avatar_content_type varchar(64);
alter table employee add column if not exists avatar_updated_at timestamp(6) with time zone;
