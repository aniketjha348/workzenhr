package com.workzenhr.platform.tenant;

/**
 * Append-only tenant audit writer for modules that must record mutations
 * without importing the settings module (ArchUnit: business-to-business
 * imports forbidden; the audit table is settings-owned). Adapter lives in
 * settings infrastructure. Rows are written under the caller's transaction
 * and tenant scope — the audit table is RLS-bound to {@code app.tenant_id},
 * so {@code tenantId} here is always the server-derived session tenant.
 *
 * <p>Insert-only through this port: the underlying table carries an
 * append-only trigger (V2) that forbids UPDATE/DELETE for everyone.
 */
public interface TenantAuditPort {

    /**
     * Records one audit row.
     *
     * @param tenantId    server-derived tenant (session / device-token row)
     * @param actorEmail  human actor email, or the machine actor for connector events
     * @param actorRole   actor role, may be {@code null}
     * @param action      stable action code (e.g. {@code biometric.device.created})
     * @param entityType  entity kind (e.g. {@code BIOMETRIC_DEVICE}), may be {@code null}
     * @param entityId    entity id, may be {@code null}
     * @param summary     human-readable summary (never secret material)
     * @param metadata    optional JSON payload, may be {@code null}
     */
    void write(
            String tenantId,
            String actorEmail,
            String actorRole,
            String action,
            String entityType,
            String entityId,
            String summary,
            String metadata);
}
