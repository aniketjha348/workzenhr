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
 * Port of Prisma {@code HrTask} (D:\hrms\prisma\schema.prisma).
 * One onboarding/offboarding checklist row. {@code employeeId},
 * {@code templateId} and {@code exitRecordId} are scalar FKs on purpose:
 * Employee belongs to the employees module and must not be imported here.
 */
@Entity
@Table(name = "hr_task",
       indexes = {
           @Index(name = "idx_hr_task_tenant_kind_status", columnList = "tenant_id, kind, status"),
           @Index(name = "idx_hr_task_tenant_employee", columnList = "tenant_id, employee_id")
       })
public class HrTask {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @Column(name = "tenant_id", length = 64, nullable = false)
    private String tenantId;

    @Column(name = "employee_id", length = 64, nullable = false)
    private String employeeId;

    @Column(name = "exit_record_id", length = 64)
    private String exitRecordId;

    /** ONBOARDING | EXIT */
    @Column(name = "kind", length = 32, nullable = false)
    private String kind = "ONBOARDING";

    @Column(name = "template_id", length = 64)
    private String templateId;

    @Column(name = "title", length = 255, nullable = false)
    private String title;

    @Column(name = "description", length = 1000)
    private String description;

    /** HR | IT | ADMIN | FINANCE | MANAGER */
    @Column(name = "category", length = 32, nullable = false)
    private String category = "HR";

    /** PENDING | IN_PROGRESS | DONE | BLOCKED */
    @Column(name = "status", length = 32, nullable = false)
    private String status = "PENDING";

    /** YYYY-MM-DD (Prisma String column, kept as String). */
    @Column(name = "due_date", length = 16)
    private String dueDate;

    @Column(name = "assignee_email", length = 255)
    private String assigneeEmail;

    @Column(name = "note", length = 1000)
    private String note;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "completed_by", length = 255)
    private String completedBy;

    /** Snapshot link: this task cannot complete while this task is open (completion gate). */
    @Column(name = "depends_on_task_id", length = 64)
    private String dependsOnTaskId;

    /** Mandatory checklist rows snapshot from the template at generation time. */
    @Column(name = "mandatory", nullable = false)
    private Boolean mandatory = false;

    /** Days before dueDate a reminder should fire (worker wiring deferred — exposed only). */
    @Column(name = "remind_before_days")
    private Integer remindBeforeDays;

    /** Template version frozen onto the task at generation (snapshot semantics). */
    @Column(name = "template_version_no")
    private Integer templateVersionNo;

    @Column(name = "completion_override_reason", length = 1000)
    private String completionOverrideReason;

    @Column(name = "completion_override_by", length = 255)
    private String completionOverrideBy;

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
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getEmployeeId() { return employeeId; }
    public void setEmployeeId(String employeeId) { this.employeeId = employeeId; }
    public String getExitRecordId() { return exitRecordId; }
    public void setExitRecordId(String exitRecordId) { this.exitRecordId = exitRecordId; }
    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }
    public String getTemplateId() { return templateId; }
    public void setTemplateId(String templateId) { this.templateId = templateId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getDueDate() { return dueDate; }
    public void setDueDate(String dueDate) { this.dueDate = dueDate; }
    public String getAssigneeEmail() { return assigneeEmail; }
    public void setAssigneeEmail(String assigneeEmail) { this.assigneeEmail = assigneeEmail; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
    public Instant getCompletedAt() { return completedAt; }
    public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }
    public String getCompletedBy() { return completedBy; }
    public void setCompletedBy(String completedBy) { this.completedBy = completedBy; }
    public String getDependsOnTaskId() { return dependsOnTaskId; }
    public void setDependsOnTaskId(String dependsOnTaskId) { this.dependsOnTaskId = dependsOnTaskId; }
    public Boolean getMandatory() { return mandatory; }
    public void setMandatory(Boolean mandatory) { this.mandatory = mandatory; }
    public Integer getRemindBeforeDays() { return remindBeforeDays; }
    public void setRemindBeforeDays(Integer remindBeforeDays) { this.remindBeforeDays = remindBeforeDays; }
    public Integer getTemplateVersionNo() { return templateVersionNo; }
    public void setTemplateVersionNo(Integer templateVersionNo) { this.templateVersionNo = templateVersionNo; }
    public String getCompletionOverrideReason() { return completionOverrideReason; }
    public void setCompletionOverrideReason(String completionOverrideReason) { this.completionOverrideReason = completionOverrideReason; }
    public String getCompletionOverrideBy() { return completionOverrideBy; }
    public void setCompletionOverrideBy(String completionOverrideBy) { this.completionOverrideBy = completionOverrideBy; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    public Instant getDeletedAt() { return deletedAt; }
    public void setDeletedAt(Instant deletedAt) { this.deletedAt = deletedAt; }
}
