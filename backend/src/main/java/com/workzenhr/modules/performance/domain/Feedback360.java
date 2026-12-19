package com.workzenhr.modules.performance.domain;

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
 * A 360-feedback request and its response (issue #113): one rater invited to
 * rate one cycle participant, with an anonymity flag.
 *
 * <p>{@code relation} is {@code SELF|PEER|REPORTEE|MANAGER}. When
 * {@code anonymous} is true the rater identity is never returned by the
 * aggregation API. {@code ratingsJson} stores {@code {questionKey: score}} for
 * the template's RATING questions; {@code status} is
 * {@code PENDING|SUBMITTED|DECLINED}.
 */
@Entity
@Table(name = "performance_feedback_360", indexes = {
        @Index(name = "idx_performance_feedback_360_tenant_rater_status",
                columnList = "tenant_id, rater_employee_id, status"),
        @Index(name = "idx_performance_feedback_360_tenant_cycle", columnList = "tenant_id, cycle_id")
})
public class Feedback360 {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "cycle_id", nullable = false)
    private String cycleId;

    @Column(name = "participant_id", nullable = false)
    private String participantId;

    @Column(name = "reviewee_employee_id", nullable = false)
    private String revieweeEmployeeId;

    @Column(name = "rater_employee_id", nullable = false)
    private String raterEmployeeId;

    @Column(name = "relation", nullable = false)
    private String relation;

    @Column(name = "anonymous", nullable = false)
    private Boolean anonymous;

    @Column(name = "status")
    private String status;

    @Column(name = "ratings_json", columnDefinition = "TEXT")
    private String ratingsJson;

    @Column(name = "comment", columnDefinition = "TEXT")
    private String comment;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Feedback360() {
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public boolean isAnonymous() {
        return Boolean.TRUE.equals(anonymous);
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

    public String getCycleId() {
        return cycleId;
    }

    public void setCycleId(String cycleId) {
        this.cycleId = cycleId;
    }

    public String getParticipantId() {
        return participantId;
    }

    public void setParticipantId(String participantId) {
        this.participantId = participantId;
    }

    public String getRevieweeEmployeeId() {
        return revieweeEmployeeId;
    }

    public void setRevieweeEmployeeId(String revieweeEmployeeId) {
        this.revieweeEmployeeId = revieweeEmployeeId;
    }

    public String getRaterEmployeeId() {
        return raterEmployeeId;
    }

    public void setRaterEmployeeId(String raterEmployeeId) {
        this.raterEmployeeId = raterEmployeeId;
    }

    public String getRelation() {
        return relation;
    }

    public void setRelation(String relation) {
        this.relation = relation;
    }

    public Boolean getAnonymous() {
        return anonymous;
    }

    public void setAnonymous(Boolean anonymous) {
        this.anonymous = anonymous;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getRatingsJson() {
        return ratingsJson;
    }

    public void setRatingsJson(String ratingsJson) {
        this.ratingsJson = ratingsJson;
    }

    public String getComment() {
        return comment;
    }

    public void setComment(String comment) {
        this.comment = comment;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public void setSubmittedAt(Instant submittedAt) {
        this.submittedAt = submittedAt;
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
}
