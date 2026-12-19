package com.workzenhr.modules.communications.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Structured engagement survey (eNPS or pulse). Polls stay lightweight;
 * surveys own question types, an anonymity threshold and a results view.
 * {@code anonymityThreshold} is the minimum response count before any
 * breakdown is shown.
 */
@Entity
@Table(name = "surveys", indexes = {
        @Index(name = "idx_surveys_tenant_status_created", columnList = "tenant_id, status, created_at")
})
public class Survey {

    public static final String KIND_ENPS = "ENPS";
    public static final String KIND_PULSE = "PULSE";
    public static final String STATUS_OPEN = "OPEN";
    public static final String STATUS_CLOSED = "CLOSED";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    /** ENPS | PULSE */
    @Column(name = "kind", nullable = false)
    private String kind = KIND_ENPS;

    /** OPEN | CLOSED */
    @Column(name = "status", nullable = false)
    private String status = STATUS_OPEN;

    @Column(name = "anonymous", nullable = false)
    private boolean anonymous = true;

    @Column(name = "anonymity_threshold", nullable = false)
    private int anonymityThreshold = 5;

    @Column(name = "closes_at")
    private Instant closesAt;

    @Column(name = "created_by_email", nullable = false)
    private String createdByEmail;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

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

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getKind() {
        return kind;
    }

    public void setKind(String kind) {
        this.kind = kind;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public boolean isAnonymous() {
        return anonymous;
    }

    public void setAnonymous(boolean anonymous) {
        this.anonymous = anonymous;
    }

    public int getAnonymityThreshold() {
        return anonymityThreshold;
    }

    public void setAnonymityThreshold(int anonymityThreshold) {
        this.anonymityThreshold = anonymityThreshold;
    }

    public Instant getClosesAt() {
        return closesAt;
    }

    public void setClosesAt(Instant closesAt) {
        this.closesAt = closesAt;
    }

    public String getCreatedByEmail() {
        return createdByEmail;
    }

    public void setCreatedByEmail(String createdByEmail) {
        this.createdByEmail = createdByEmail;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }
}
