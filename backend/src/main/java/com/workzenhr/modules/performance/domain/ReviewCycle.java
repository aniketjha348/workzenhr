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
 * One appraisal cycle (issue #113): a named period launched from an
 * {@link AppraisalTemplate} that walks through the stage sequence
 * {@code SELF -> MANAGER -> CALIBRATION -> SHARE -> ACKNOWLEDGE -> CLOSED}.
 *
 * <p>The cycle stage is the HR-controlled gate for every participant action;
 * per-participant progress is kept on {@link CycleParticipant}. Date columns
 * stay {@code YYYY-MM-DD} strings, matching the existing performance entities.
 */
@Entity
@Table(name = "performance_review_cycle", indexes = {
        @Index(name = "idx_performance_review_cycle_tenant_status", columnList = "tenant_id, status")
})
public class ReviewCycle {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "template_id", nullable = false)
    private String templateId;

    @Column(name = "period_start", nullable = false)
    private String periodStart;

    @Column(name = "period_end", nullable = false)
    private String periodEnd;

    /** SELF | MANAGER | CALIBRATION | SHARE | ACKNOWLEDGE | CLOSED. */
    @Column(name = "stage")
    private String stage;

    /** DRAFT | ACTIVE | COMPLETED. */
    @Column(name = "status")
    private String status;

    @Column(name = "self_due_date")
    private String selfDueDate;

    @Column(name = "manager_due_date")
    private String managerDueDate;

    @Column(name = "calibration_due_date")
    private String calibrationDueDate;

    @Column(name = "share_due_date")
    private String shareDueDate;

    @Column(name = "acknowledge_due_date")
    private String acknowledgeDueDate;

    @Column(name = "created_by_email")
    private String createdByEmail;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public ReviewCycle() {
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

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getTemplateId() {
        return templateId;
    }

    public void setTemplateId(String templateId) {
        this.templateId = templateId;
    }

    public String getPeriodStart() {
        return periodStart;
    }

    public void setPeriodStart(String periodStart) {
        this.periodStart = periodStart;
    }

    public String getPeriodEnd() {
        return periodEnd;
    }

    public void setPeriodEnd(String periodEnd) {
        this.periodEnd = periodEnd;
    }

    public String getStage() {
        return stage;
    }

    public void setStage(String stage) {
        this.stage = stage;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getSelfDueDate() {
        return selfDueDate;
    }

    public void setSelfDueDate(String selfDueDate) {
        this.selfDueDate = selfDueDate;
    }

    public String getManagerDueDate() {
        return managerDueDate;
    }

    public void setManagerDueDate(String managerDueDate) {
        this.managerDueDate = managerDueDate;
    }

    public String getCalibrationDueDate() {
        return calibrationDueDate;
    }

    public void setCalibrationDueDate(String calibrationDueDate) {
        this.calibrationDueDate = calibrationDueDate;
    }

    public String getShareDueDate() {
        return shareDueDate;
    }

    public void setShareDueDate(String shareDueDate) {
        this.shareDueDate = shareDueDate;
    }

    public String getAcknowledgeDueDate() {
        return acknowledgeDueDate;
    }

    public void setAcknowledgeDueDate(String acknowledgeDueDate) {
        this.acknowledgeDueDate = acknowledgeDueDate;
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
}
