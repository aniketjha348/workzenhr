package com.workzenhr.modules.payroll.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/**
 * A pay group (Wave R1; table {@code payroll_pay_group} from V19): a named
 * single-criterion slice of the workforce (LOCATION / DEPARTMENT /
 * EMPLOYEE_TYPE / REPORTING_TAG + {@code criteriaValue}) that a payroll run
 * can be scoped to via {@code payroll_runs.pay_group_id}. Deletes are soft
 * deletes live-name unique per tenant (partial index in V19; the entity
 * declares no unique constraint, mirroring {@link PayrollArrearsLine}).
 * Membership resolution lives in {@code PayGroupMembershipResolver};
 * EMPLOYEE_TYPE criteria are refused there until a port exposes
 * employmentType (documented there, not silently skipped).
 */
@Entity
@Table(name = "payroll_pay_group")
public class PayrollPayGroup {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "name")
    private String name;

    /** LOCATION | DEPARTMENT | EMPLOYEE_TYPE | REPORTING_TAG (V19 CHECK). */
    @Column(name = "criteria_type")
    private String criteriaType;

    /** Free-text criterion value (location id/text, department id, manager employee id). */
    @Column(name = "criteria_value", columnDefinition = "TEXT")
    private String criteriaValue;

    @Column(name = "is_active")
    private Boolean isActive;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public PayrollPayGroup() {
    }

    public PayrollPayGroup(String id) {
        this.id = id;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getCriteriaType() { return criteriaType; }
    public void setCriteriaType(String criteriaType) { this.criteriaType = criteriaType; }

    public String getCriteriaValue() { return criteriaValue; }
    public void setCriteriaValue(String criteriaValue) { this.criteriaValue = criteriaValue; }

    public Boolean getIsActive() { return isActive; }
    public void setIsActive(Boolean isActive) { this.isActive = isActive; }

    public LocalDateTime getDeletedAt() { return deletedAt; }
    public void setDeletedAt(LocalDateTime deletedAt) { this.deletedAt = deletedAt; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
