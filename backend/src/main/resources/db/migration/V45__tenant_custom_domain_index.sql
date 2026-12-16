-- Tenant host resolution (TenantRegistryAdapter.findByCustomDomain) runs on
-- every tenant request; custom_domain had no index (seq scan per request).
-- Partial index: most tenants use the slug subdomain, custom_domain is NULL.

CREATE INDEX IF NOT EXISTS idx_tenant_custom_domain
    ON tenant (custom_domain) WHERE custom_domain IS NOT NULL;
