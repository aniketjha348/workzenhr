package com.workzenhr.platform.tenant;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Read-only tenant directory for platform-console modules that must show
 * tenant names/branding without importing the tenant-owning module
 * (billing lists, payment invoices).
 *
 * <p>Platform scope only: the caller is a platform session, and nothing here
 * accepts a tenant id as authorization — it is a display lookup.
 */
public interface TenantDirectoryPort {

    /** Display facts for one tenant, or empty when it no longer exists. */
    Optional<TenantDirectoryEntry> findById(String tenantId);

    /** Display facts for the given ids (missing ids simply absent from the result). */
    List<TenantDirectoryEntry> findByIds(Collection<String> tenantIds);

    /**
     * Display facts for one tenant by its subdomain slug (case-insensitive),
     * or empty when no such tenant exists. Used by the tenant login page to
     * resolve the workspace before credentials are entered.
     */
    default Optional<TenantDirectoryEntry> findBySlug(String slug) {
        return Optional.empty();
    }

    /**
     * Ids of non-deleted tenants whose name contains {@code search}
     * (case-insensitive), capped at {@code limit}. Empty search returns an
     * empty list — callers do not run a name filter in that case.
     */
    List<String> findIdsByNameContains(String search, int limit);

    /**
     * Ids of live (not DELETED) tenants, oldest first, capped at
     * {@code limit}. Used by scheduled jobs that must act per tenant
     * (background maintenance has no session to derive a tenant from).
     */
    List<String> activeTenantIds(int limit);
}
