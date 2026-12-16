package com.workzenhr.platform.tenant;

import java.util.Optional;

/**
 * Read-only tenant profile lookup for modules that need the workspace's own
 * display facts (letter PDFs, onboarding checklist). The tenant id must come
 * from the authenticated session; this port never accepts a request-supplied
 * id as authorization.
 */
public interface TenantProfilePort {

    /** Profile of the given tenant, or empty when it no longer exists. */
    Optional<TenantProfile> findById(String tenantId);
}
