package com.workzenhr.modules.approvals.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/**
 * One materialised step of an approval chain, created per request when a
 * workflow chain is started. Port of the Prisma {@code ApprovalStep} model.
 *
 * <p>{@code workflowId} is kept as a plain column (no JPA association) to
 * keep field types simple; the Prisma relation is reconstituted by the
 * service layer through {@code ApprovalWorkflowRepository}.
 */
@Entity
@Table(name = "approval_step")
public class ApprovalStep {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id")
    private String tenantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "module")
    private ApprovalModule module;

    @Column(name = "entity_type")
    private String entityType;

    @Column(name = "entity_id")
    private String entityId;

    @Column(name = "workflow_id")
    private String workflowId;

    @Column(name = "level")
    private Integer level;

    /**
     * Approval mode of this step's level (null = SINGLE for rows created
     * before V11). Stored as the mode name rather than an enum type so an
     * unknown future value fails loudly only when read, per row.
     */
    @Column(name = "mode")
    private String mode;

    @Enumerated(EnumType.STRING)
    @Column(name = "approver_type")
    private ApproverType approverType;

    @Column(name = "approver_role")
    private String approverRole;

    @Column(name = "approver_user_id")
    private String approverUserId;

    @Column(name = "approver_email")
    private String approverEmail;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private ApprovalStepStatus status;

    @Column(name = "note")
    private String note;

    @Column(name = "acted_at")
    private LocalDateTime actedAt;

    @Column(name = "acted_by_email")
    private String actedByEmail;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    public ApprovalStep() {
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

    public ApprovalModule getModule() {
        return module;
    }

    public void setModule(ApprovalModule module) {
        this.module = module;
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

    public String getWorkflowId() {
        return workflowId;
    }

    public void setWorkflowId(String workflowId) {
        this.workflowId = workflowId;
    }

    public String getMode() {
        return mode;
    }

    public void setMode(String mode) {
        this.mode = mode;
    }

    public Integer getLevel() {
        return level;
    }

    public void setLevel(Integer level) {
        this.level = level;
    }

    public ApproverType getApproverType() {
        return approverType;
    }

    public void setApproverType(ApproverType approverType) {
        this.approverType = approverType;
    }

    public String getApproverRole() {
        return approverRole;
    }

    public void setApproverRole(String approverRole) {
        this.approverRole = approverRole;
    }

    public String getApproverUserId() {
        return approverUserId;
    }

    public void setApproverUserId(String approverUserId) {
        this.approverUserId = approverUserId;
    }

    public String getApproverEmail() {
        return approverEmail;
    }

    public void setApproverEmail(String approverEmail) {
        this.approverEmail = approverEmail;
    }

    public ApprovalStepStatus getStatus() {
        return status;
    }

    public void setStatus(ApprovalStepStatus status) {
        this.status = status;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public LocalDateTime getActedAt() {
        return actedAt;
    }

    public void setActedAt(LocalDateTime actedAt) {
        this.actedAt = actedAt;
    }

    public String getActedByEmail() {
        return actedByEmail;
    }

    public void setActedByEmail(String actedByEmail) {
        this.actedByEmail = actedByEmail;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
