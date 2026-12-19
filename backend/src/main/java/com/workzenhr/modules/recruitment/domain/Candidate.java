package com.workzenhr.modules.recruitment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.Objects;

/**
 * Candidate (Prisma {@code Candidate}, {@code schema.prisma:1233}).
 *
 * <p>{@code jobOpeningId} is a plain scalar FK to {@code JobOpening} in this module; the job
 * title shown on DTOs is resolved by the service layer via {@code JobOpeningRepository}. Same
 * simplification applies to {@code Interview.candidateId}.</p>
 */
@Entity
@Table(
        name = "candidate",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_candidate_tenant_job_email",
                    columnNames = {"tenant_id", "job_opening_id", "email"})
        },
        indexes = {
            @Index(name = "idx_candidate_tenant_stage", columnList = "tenant_id,stage"),
            @Index(name = "idx_candidate_tenant_job_stage", columnList = "tenant_id,job_opening_id,stage")
        })
public class Candidate {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", length = 255, nullable = false, updatable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "job_opening_id", nullable = false)
    private String jobOpeningId;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "email", nullable = false)
    private String email;

    @Column(name = "phone")
    private String phone;

    @Column(name = "source") // careers_page | referral | linkedin | agency | other
    private String source;

    @Column(name = "stage", nullable = false)
    private String stage = "APPLIED"; // APPLIED | SCREENING | INTERVIEW | OFFER | HIRED | REJECTED

    @Column(name = "rating")
    private Integer rating;

    @Column(name = "summary", length = 2000)
    private String summary;

    @Column(name = "notes", length = 4000)
    private String notes;

    /** Comma-separated recruiter labels (normalized by the service), V61. */
    @Column(name = "tags", length = 1000)
    private String tags;

    /** Silver-medalist pool: keeps a candidate discoverable after the opening closes (V61). */
    @Column(name = "talent_pool", nullable = false)
    private boolean talentPool;

    /** Documents-owned resume file id (V62); the file itself stays in the documents module. */
    @Column(name = "resume_document_id", length = 255)
    private String resumeDocumentId;

    @Column(name = "applied_at", nullable = false)
    private Instant appliedAt;

    @Column(name = "hired_at") // stamped when the stage transitions to HIRED
    private Instant hiredAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Candidate() {}

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (appliedAt == null) {
            appliedAt = now;
        }
        if (updatedAt == null) {
            updatedAt = now;
        }
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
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

    public String getJobOpeningId() {
        return jobOpeningId;
    }

    public void setJobOpeningId(String jobOpeningId) {
        this.jobOpeningId = jobOpeningId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getStage() {
        return stage;
    }

    public void setStage(String stage) {
        this.stage = stage;
    }

    public Integer getRating() {
        return rating;
    }

    public void setRating(Integer rating) {
        this.rating = rating;
    }

    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public String getTags() {
        return tags;
    }

    public void setTags(String tags) {
        this.tags = tags;
    }

    public boolean isTalentPool() {
        return talentPool;
    }

    public void setTalentPool(boolean talentPool) {
        this.talentPool = talentPool;
    }

    public String getResumeDocumentId() {
        return resumeDocumentId;
    }

    public void setResumeDocumentId(String resumeDocumentId) {
        this.resumeDocumentId = resumeDocumentId;
    }

    public Instant getAppliedAt() {
        return appliedAt;
    }

    public void setAppliedAt(Instant appliedAt) {
        this.appliedAt = appliedAt;
    }

    public Instant getHiredAt() {
        return hiredAt;
    }

    public void setHiredAt(Instant hiredAt) {
        this.hiredAt = hiredAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Candidate other)) {
            return false;
        }
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return Candidate.class.hashCode();
    }
}
