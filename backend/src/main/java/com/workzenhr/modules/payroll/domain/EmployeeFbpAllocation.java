package com.workzenhr.modules.payroll.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One employee's Flexible Benefit choice for one plan head in one financial
 * year (table {@code employee_fbp_allocation} from V20): the full-month
 * amount the employee chose for that component, before any limit clamp or
 * paid-days proration (both are {@code FbpCalculator} concerns at compute
 * time). Unique per (tenant, employee, plan, component, financial year);
 * the write path upserts on that key and resurrects a soft-deleted row
 * rather than inserting a duplicate.
 */
@Entity
@Table(name = "employee_fbp_allocation",
        uniqueConstraints = @UniqueConstraint(columnNames =
                {"tenant_id", "employee_id", "plan_id", "component_id", "financial_year"}))
public class EmployeeFbpAllocation {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id; // Prisma cuid

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "employee_id")
    private String employeeId;

    @Column(name = "plan_id")
    private String planId;

    @Column(name = "component_id")
    private String componentId;

    @Column(name = "monthly_amount", precision = 14, scale = 2)
    private BigDecimal monthlyAmount;

    @Column(name = "financial_year")
    private String financialYear;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    public EmployeeFbpAllocation() {
    }

    public EmployeeFbpAllocation(String id) {
        this.id = id;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }

    public String getEmployeeId() { return employeeId; }
    public void setEmployeeId(String employeeId) { this.employeeId = employeeId; }

    public String getPlanId() { return planId; }
    public void setPlanId(String planId) { this.planId = planId; }

    public String getComponentId() { return componentId; }
    public void setComponentId(String componentId) { this.componentId = componentId; }

    public BigDecimal getMonthlyAmount() { return monthlyAmount; }
    public void setMonthlyAmount(BigDecimal monthlyAmount) { this.monthlyAmount = monthlyAmount; }

    public String getFinancialYear() { return financialYear; }
    public void setFinancialYear(String financialYear) { this.financialYear = financialYear; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }

    public LocalDateTime getDeletedAt() { return deletedAt; }
    public void setDeletedAt(LocalDateTime deletedAt) { this.deletedAt = deletedAt; }
}
