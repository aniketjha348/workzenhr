-- Session idle timeout (#21).
--
-- expiresAt stays the absolute cap (30 days from creation); lastUsedAt adds
-- an idle bound on top: the auth session filter revokes a session whose last
-- activity is older than the configured idle timeout (default 8h) and
-- refreshes this column (throttled) on every authenticated request.
--
-- Nullable: rows from before this migration fall back to created_at for the
-- first idle check and are stamped on their next request.

ALTER TABLE session ADD COLUMN IF NOT EXISTS last_used_at timestamp(6) with time zone;
