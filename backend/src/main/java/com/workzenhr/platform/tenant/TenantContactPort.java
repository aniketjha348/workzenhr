package com.workzenhr.platform.tenant;

import java.util.Optional;

/**
 * Read-only tenant contact lookup for modules that must send tenant-facing
 * mail (billing reminders) without importing the platformadmin module.
 *
 * <p>Only the workspace owner contact is exposed: name, email and the
 * display/slug facts needed to build a link back to the workspace. Never
 * credentials or employee data. The adapter lives in platformadmin
 * infrastructure and is backed by the tenant row.
 */
public interface TenantContactPort {

    /** Owner contact for one tenant (all values server-derived). */
    record OwnerContact(
            String tenantId,
            String tenantName,
            String tenantSlug,
            String ownerName,
            String ownerEmail) {
    }

    /** Owner contact, empty when the tenant does not exist. */
    Optional<OwnerContact> ownerOf(String tenantId);
}
