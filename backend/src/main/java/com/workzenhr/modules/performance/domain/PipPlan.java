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
 * A performance improvement plan (issue #113): objectives, a check-in
 * schedule and an outcome state for one employee.
 *
 * <p>{@code objectivesJson} is an array of
 * {@code {title,target,status}}; {@code checkinsJson} an array of
 * {@code {date,note,status}}. {@code outcome} is
 * {@code ACTIVE|COMPLETED|EXTENDED|TERMINATED}. Access is restricted to the
 * employee, their manager reviewer and HR (enforced in the service).
 */
@Entity
@Table(name = "performance_pip_plan", indexes = {
        @Index(name = "idx_performance_pip_plan_tenant_employee", columnList = "tenant_id, employee_id"),
        @Index(name = "idx_performance_pip_plan_tenant_outcome", columnList = "tenant_id, outcome")
})
public class PipPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "employee_id", nullable = false)
    private String employeeId;

    @Column(name = "manager_employee_id")
    private String managerEmployeeId;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "reason", columnDefinition = "TEXT")
    private String reason;

    @Column(name = "objectives_json", nullable = false, columnDefinition = "TEXT")
    private String objectivesJson;

    @Column(name = "checkins_json", nullable = false, columnDefinition = "TEXT")
    private String checkinsJson;

    @Column(name = "start_date", nullable = false)
    private String startDate;

    @Column(name = "end_date", nullable = false)
    private String endDate;

    @Column(name = "outcome")
    private String outcome;

    @Column(name = "outcome_note", columnDefinition = "TEXT")
    private String outcomeNote;

    @Column(name = "created_by_email")
    private String createdByEmail;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public PipPlan() {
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

    public String getEmployeeId() {
        return employeeId;
    }

    public void setEmployeeId(String employeeId) {
        this.employeeId = employeeId;
    }

    public String getManagerEmployeeId() {
        return managerEmployeeId;
    }

    public void setManagerEmployeeId(String managerEmployeeId) {
        this.managerEmployeeId = managerEmployeeId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getObjectivesJson() {
        return objectivesJson;
    }

    public void setObjectivesJson(String objectivesJson) {
        this.objectivesJson = objectivesJson;
    }

    public String getCheckinsJson() {
        return checkinsJson;
    }

    public void setCheckinsJson(String checkinsJson) {
        this.checkinsJson = checkinsJson;
    }

    public String getStartDate() {
        return startDate;
    }

    public void setStartDate(String startDate) {
        this.startDate = startDate;
    }

    public String getEndDate() {
        return endDate;
    }

    public void setEndDate(String endDate) {
        this.endDate = endDate;
    }

    public String getOutcome() {
        return outcome;
    }

    public void setOutcome(String outcome) {
        this.outcome = outcome;
    }

    public String getOutcomeNote() {
        return outcomeNote;
    }

    public void setOutcomeNote(String outcomeNote) {
        this.outcomeNote = outcomeNote;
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
