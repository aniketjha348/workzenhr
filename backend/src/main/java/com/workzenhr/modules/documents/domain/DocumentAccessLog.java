package com.workzenhr.modules.documents.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Prisma model {@code DocumentAccessLog} — append-only per-download access
 * trail. {@code action}: DOWNLOAD (VIEW reserved). {@code userId} is a
 * TenantUser id (auth module), {@code documentId} a scalar reference to
 * {@link Document}; no JPA relations, mirroring the simple-types rule.
 */
@Entity
@Table(
        name = "document_access_log",
        indexes = {
            @Index(name = "idx_document_access_log_tenant_document_created", columnList = "tenant_id, document_id, created_at")
        })
public class DocumentAccessLog {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 64)
    private String tenantId;

    @Column(name = "document_id", nullable = false, length = 255)
    private String documentId;

    /** Version downloaded (V66); null means the document row / a legacy entry. */
    @Column(name = "document_version_id", length = 36)
    private String documentVersionId;

    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;

    @Column(name = "action", nullable = false, length = 64)
    private String action = "DOWNLOAD";

    @Column(name = "ip", length = 255)
    private String ip;

    /** Actor email captured from the session at write time (V41); null on legacy rows. */
    @Column(name = "actor_email", length = 255)
    private String actorEmail;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public DocumentAccessLog() {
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

    public String getDocumentId() {
        return documentId;
    }

    public void setDocumentId(String documentId) {
        this.documentId = documentId;
    }

    public String getDocumentVersionId() {
        return documentVersionId;
    }

    public void setDocumentVersionId(String documentVersionId) {
        this.documentVersionId = documentVersionId;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }

    public String getIp() {
        return ip;
    }

    public void setIp(String ip) {
        this.ip = ip;
    }

    public String getActorEmail() {
        return actorEmail;
    }

    public void setActorEmail(String actorEmail) {
        this.actorEmail = actorEmail;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
