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
 * One employee inside a {@link ReviewCycle} (issue #113), with the
 * stage-locked rating trail: self → manager → calibration → final.
 *
 * <p>{@code finalRating} is copied from the calibrated (or manager) rating
 * when the cycle enters SHARE and is only exposed to the employee once
 * {@code sharedAt} is stamped (acceptance criterion 3). {@code potentialRating}
 * is the HR-only 1–3 input for the 9-box calibration grid.
 */
@Entity
@Table(name = "performance_cycle_participant", indexes = {
        @Index(name = "idx_performance_cycle_participant_tenant_employee", columnList = "tenant_id, employee_id"),
        @Index(name = "idx_performance_cycle_participant_tenant_reviewer", columnList = "tenant_id, reviewer_id")
})
public class CycleParticipant {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "cycle_id", nullable = false)
    private String cycleId;

    @Column(name = "employee_id", nullable = false)
    private String employeeId;

    @Column(name = "reviewer_id")
    private String reviewerId;

    /** SELF | MANAGER | CALIBRATION | SHARE | ACKNOWLEDGE | DONE. */
    @Column(name = "stage")
    private String stage;

    @Column(name = "potential_rating")
    private Integer potentialRating;

    @Column(name = "self_rating")
    private Double selfRating;

    @Column(name = "self_comment", columnDefinition = "TEXT")
    private String selfComment;

    @Column(name = "manager_rating")
    private Double managerRating;

    @Column(name = "manager_comment", columnDefinition = "TEXT")
    private String managerComment;

    @Column(name = "calibrated_rating")
    private Double calibratedRating;

    @Column(name = "final_rating")
    private Double finalRating;

    @Column(name = "shared_at")
    private Instant sharedAt;

    @Column(name = "acknowledged_at")
    private Instant acknowledgedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public CycleParticipant() {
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

    public String getEmployeeId() {
        return employeeId;
    }

    public void setEmployeeId(String employeeId) {
        this.employeeId = employeeId;
    }

    public String getReviewerId() {
        return reviewerId;
    }

    public void setReviewerId(String reviewerId) {
        this.reviewerId = reviewerId;
    }

    public String getStage() {
        return stage;
    }

    public void setStage(String stage) {
        this.stage = stage;
    }

    public Integer getPotentialRating() {
        return potentialRating;
    }

    public void setPotentialRating(Integer potentialRating) {
        this.potentialRating = potentialRating;
    }

    public Double getSelfRating() {
        return selfRating;
    }

    public void setSelfRating(Double selfRating) {
        this.selfRating = selfRating;
    }

    public String getSelfComment() {
        return selfComment;
    }

    public void setSelfComment(String selfComment) {
        this.selfComment = selfComment;
    }

    public Double getManagerRating() {
        return managerRating;
    }

    public void setManagerRating(Double managerRating) {
        this.managerRating = managerRating;
    }

    public String getManagerComment() {
        return managerComment;
    }

    public void setManagerComment(String managerComment) {
        this.managerComment = managerComment;
    }

    public Double getCalibratedRating() {
        return calibratedRating;
    }

    public void setCalibratedRating(Double calibratedRating) {
        this.calibratedRating = calibratedRating;
    }

    public Double getFinalRating() {
        return finalRating;
    }

    public void setFinalRating(Double finalRating) {
        this.finalRating = finalRating;
    }

    public Instant getSharedAt() {
        return sharedAt;
    }

    public void setSharedAt(Instant sharedAt) {
        this.sharedAt = sharedAt;
    }

    public Instant getAcknowledgedAt() {
        return acknowledgedAt;
    }

    public void setAcknowledgedAt(Instant acknowledgedAt) {
        this.acknowledgedAt = acknowledgedAt;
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
