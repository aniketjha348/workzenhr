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
 * One head of a {@link FbpPlan} (table {@code fbp_plan_component} from V20):
 * a {@link SalaryComponent} plus the benefit rules for that head — a monthly
 * employee limit ({@code null} = no cap; the cap is also the tax-exempt cap
 * for REIMBURSEMENT heads) and the restrict-override flag (Zoho: the
 * employee may take the full limit or nothing, never a part amount; the DB
 * CHECK and {@code FbpCalculator} both require a positive limit when set).
 * Unique per (tenant, plan, component); replaced wholesale on plan update,
 * mirroring {@link TemplateComponent}.
 */
@Entity
@Table(name = "fbp_plan_component",
        uniqueConstraints = @UniqueConstraint(columnNames = {"tenant_id", "plan_id", "component_id"}))
public class FbpPlanComponent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id; // Prisma cuid

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "plan_id")
    private String planId;

    @Column(name = "component_id")
    private String componentId;

    @Column(name = "monthly_limit", precision = 14, scale = 2)
    private BigDecimal monthlyLimit;

    @Column(name = "restrict_override")
    private Boolean restrictOverride;

    @Column(name = "sort_order")
    private Integer sortOrder;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    public FbpPlanComponent() {
    }

    public FbpPlanComponent(String id) {
        this.id = id;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }

    public String getPlanId() { return planId; }
    public void setPlanId(String planId) { this.planId = planId; }

    public String getComponentId() { return componentId; }
    public void setComponentId(String componentId) { this.componentId = componentId; }

    public BigDecimal getMonthlyLimit() { return monthlyLimit; }
    public void setMonthlyLimit(BigDecimal monthlyLimit) { this.monthlyLimit = monthlyLimit; }

    public Boolean getRestrictOverride() { return restrictOverride; }
    public void setRestrictOverride(Boolean restrictOverride) { this.restrictOverride = restrictOverride; }

    public Integer getSortOrder() { return sortOrder; }
    public void setSortOrder(Integer sortOrder) { this.sortOrder = sortOrder; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }

    public LocalDateTime getDeletedAt() { return deletedAt; }
    public void setDeletedAt(LocalDateTime deletedAt) { this.deletedAt = deletedAt; }
}
