package com.workzenhr.modules.settings.infrastructure;

import com.workzenhr.modules.settings.domain.TenantAuditLog;
import com.workzenhr.platform.tenant.TenantAuditPort;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Settings-owned adapter for {@link TenantAuditPort}: appends rows to the
 * settings-owned {@code tenant_audit_log} table (RLS-bound, append-only by
 * trigger). The caller supplies the server-derived tenant; this adapter
 * never derives identity itself.
 */
@Component
public class TenantAuditPortAdapter implements TenantAuditPort {

    private final TenantAuditLogRepository tenantAuditLogRepository;

    public TenantAuditPortAdapter(TenantAuditLogRepository tenantAuditLogRepository) {
        this.tenantAuditLogRepository = tenantAuditLogRepository;
    }

    @Override
    public void write(
            String tenantId,
            String actorEmail,
            String actorRole,
            String action,
            String entityType,
            String entityId,
            String summary,
            String metadata) {
        if (tenantId == null || tenantId.isBlank()) {
            throw new IllegalStateException("Tenant audit write requires a server-derived tenant id");
        }
        TenantAuditLog log = new TenantAuditLog(
                UUID.randomUUID().toString(),
                tenantId,
                actorEmail == null || actorEmail.isBlank() ? "system" : actorEmail,
                action,
                summary);
        log.setActorRole(actorRole);
        log.setEntityType(entityType);
        log.setEntityId(entityId);
        log.setMetadata(metadata);
        log.setCreatedAt(Instant.now());
        tenantAuditLogRepository.save(log);
    }
}
