package com.workzenhr.modules.lifecycle.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * One HR field-level correction request against a {@link PreboardingRecord}
 * (Zoho candidate-portal field review): HR flags a submitted field with a
 * comment, the candidate resubmits with {@code candidateResponse}, HR
 * resolves it. Statuses: OPEN | RESOLVED. A record with any OPEN review
 * cannot be verified/converted. {@code preboardingId} is a scalar FK in this
 * module (composite FK enforced in V14).
 */
@Entity
@Table(name = "preboarding_field_review",
       indexes = @Index(name = "idx_preboarding_field_review_tenant_record_status",
                        columnList = "tenant_id, preboarding_id, status"))
public class PreboardingFieldReview {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @Column(name = "tenant_id", length = 64, nullable = false)
    private String tenantId;

    @Column(name = "preboarding_id", length = 64, nullable = false)
    private String preboardingId;

    /** Preboarding payload field name (allowlisted in PreboardingServiceImpl). */
    @Column(name = "field_name", length = 64, nullable = false)
    private String fieldName;

    @Column(name = "comment", length = 1000, nullable = false)
    private String comment;

    /** OPEN | RESOLVED */
    @Column(name = "status", length = 32, nullable = false)
    private String status = "OPEN";

    @Column(name = "candidate_response", length = 1000)
    private String candidateResponse;

    @Column(name = "resolution_note", length = 1000)
    private String resolutionNote;

    @Column(name = "raised_by", length = 255)
    private String raisedBy;

    @Column(name = "raised_at")
    private Instant raisedAt;

    @Column(name = "resolved_by", length = 255)
    private String resolvedBy;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        if (updatedAt == null) {
            updatedAt = now;
        }
        if (raisedAt == null) {
            raisedAt = now;
        }
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getPreboardingId() { return preboardingId; }
    public void setPreboardingId(String preboardingId) { this.preboardingId = preboardingId; }
    public String getFieldName() { return fieldName; }
    public void setFieldName(String fieldName) { this.fieldName = fieldName; }
    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getCandidateResponse() { return candidateResponse; }
    public void setCandidateResponse(String candidateResponse) { this.candidateResponse = candidateResponse; }
    public String getResolutionNote() { return resolutionNote; }
    public void setResolutionNote(String resolutionNote) { this.resolutionNote = resolutionNote; }
    public String getRaisedBy() { return raisedBy; }
    public void setRaisedBy(String raisedBy) { this.raisedBy = raisedBy; }
    public Instant getRaisedAt() { return raisedAt; }
    public void setRaisedAt(Instant raisedAt) { this.raisedAt = raisedAt; }
    public String getResolvedBy() { return resolvedBy; }
    public void setResolvedBy(String resolvedBy) { this.resolvedBy = resolvedBy; }
    public Instant getResolvedAt() { return resolvedAt; }
    public void setResolvedAt(Instant resolvedAt) { this.resolvedAt = resolvedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    public Instant getDeletedAt() { return deletedAt; }
    public void setDeletedAt(Instant deletedAt) { this.deletedAt = deletedAt; }
}
