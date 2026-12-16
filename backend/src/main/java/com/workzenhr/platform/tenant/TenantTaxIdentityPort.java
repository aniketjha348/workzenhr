package com.workzenhr.platform.tenant;

/**
 * Tenant-level tax-deductor identity (TAN/PAN) needed by payroll's
 * statutory exports, which must not import the settings module (ArchUnit
 * boundary). Adapter lives in settings infrastructure over the tenant
 * statutory profile; both values are nullable when not configured.
 */
public interface TenantTaxIdentityPort {

    /** @param tan deductor TAN (nullable; upper-case at export time) @param pan deductor PAN (nullable) */
    record TenantTaxIdentity(String tan, String pan) {
    }

    /** The tenant's tax identity; never null (blank fields when unconfigured). */
    TenantTaxIdentity find(String tenantId);
}
