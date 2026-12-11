package com.workzenhr.modules.settings.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Prisma {@code TenantAuditLog} — rows written by the shared
 * {@code writeTenantAudit} helper for every tenant-scoped mutation, read
 * here by the settings audit-log viewer ({@code audit:read}). Settings owns
 * the tenant audit viewer per TS plan §5.10; the platform audit log
 * ({@code PlatformAuditLog}) is a different model owned by platformadmin
 * and is deliberately not mapped here.
 *
 * <p>Prisma has no {@code @@map} for this model, so the table name is the
 * snake_case form {@code tenant_audit_log}; Prisma index
 * {@code @@index([tenantId, createdAt])} is mirrored.
 */
@Entity
@Table(
        name = "tenant_audit_log",
        indexes = @Index(name = "idx_tenant_audit_log_tenant_created", columnList = "tenant_id, created_at"))
public class TenantAuditLog {

    /** Prisma: {@code String @id @default(cuid())} — cuid assigned by the application, so no JPA generation. */
    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "actor_email", nullable = false)
    private String actorEmail;

    @Column(name = "actor_role")
    private String actorRole;

    @Column(name = "action", nullable = false)
    private String action;

    @Column(name = "entity_type")
    private String entityType;

    @Column(name = "entity_id")
    private String entityId;

    @Column(name = "summary", nullable = false, length = 512)
    private String summary;

    /** JSON payload, as written by {@code writeTenantAudit}; not exposed in the audit DTO. */
    @Column(name = "metadata", columnDefinition = "TEXT")
    private String metadata;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected TenantAuditLog() {
    }

    public TenantAuditLog(
            String id, String tenantId, String actorEmail, String action, String summary) {
        this.id = id;
        this.tenantId = tenantId;
        this.actorEmail = actorEmail;
        this.action = action;
        this.summary = summary;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getTenantId() {
        return tenantId;
    }

    public void setTenantId(String tenantId) {
        this.tenantId = tenantId;
    }

    public String getActorEmail() {
        return actorEmail;
    }

    public void setActorEmail(String actorEmail) {
        this.actorEmail = actorEmail;
    }

    public String getActorRole() {
        return actorRole;
    }

    public void setActorRole(String actorRole) {
        this.actorRole = actorRole;
    }

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }

    public String getEntityType() {
        return entityType;
    }

    public void setEntityType(String entityType) {
        this.entityType = entityType;
    }

    public String getEntityId() {
        return entityId;
    }

    public void setEntityId(String entityId) {
        this.entityId = entityId;
    }

    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }

    public String getMetadata() {
        return metadata;
    }

    public void setMetadata(String metadata) {
        this.metadata = metadata;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
