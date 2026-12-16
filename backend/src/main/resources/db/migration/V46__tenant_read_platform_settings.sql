-- Tenant-bound transactions read platform settings (feature flags +
-- maintenance) for the tenant session payload (TenantSessionInfoService.
-- forTenant via PlatformSettingsAdapter). workzenhr_app had no grant on
-- platform_setting and its RLS policy only passes at app.scope='platform',
-- so tenant-host login failed with 42501 permission denied once the RLS
-- transaction binding became active in production.
--
-- Least-privilege fix: SELECT-only grant plus a SELECT policy restricted to
-- the two tenant-safe keys the client-safe contract exposes
-- (PlatformSettingsData: features + maintenance). Writes stay platform-only.

GRANT SELECT ON platform_setting TO workzenhr_app;

CREATE POLICY rls_platform_setting_app_read ON platform_setting
    FOR SELECT TO workzenhr_app
    USING (key IN ('features', 'maintenance'));
