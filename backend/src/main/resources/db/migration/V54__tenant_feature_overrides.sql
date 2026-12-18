-- SEC-02: per-tenant feature overrides (JSON object of module feature-flag
-- key -> boolean, e.g. {"attendance": false}).
--
-- Overrides only NARROW what a tenant can use: a module is enabled only when
-- the global platform switch (platform_settings.features) is not false AND
-- this tenant's override is not false. NULL/empty = no overrides.
-- The tenant table already has RLS, so the new column inherits row scoping.
ALTER TABLE tenant ADD COLUMN IF NOT EXISTS feature_overrides TEXT;
