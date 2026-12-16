package com.workzenhr.platform.tenant;

/**
 * Tenant display facts the platform console needs (billing lists, invoices).
 * Never contains credentials or owner PII beyond the workspace name.
 *
 * @param id         tenant id
 * @param name       workspace display name
 * @param slug       subdomain slug
 * @param logoText   1-3 character logo text (may be null)
 * @param brandColor brand colour hex (may be null)
 * @param status     lifecycle status (ACTIVE/TRIAL/SUSPENDED/…), never null
 */
public record TenantDirectoryEntry(
        String id,
        String name,
        String slug,
        String logoText,
        String brandColor,
        String status) {

    /** Backwards-compatible factory for callers that do not carry a status. */
    public TenantDirectoryEntry(String id, String name, String slug, String logoText, String brandColor) {
        this(id, name, slug, logoText, brandColor, "ACTIVE");
    }
}
