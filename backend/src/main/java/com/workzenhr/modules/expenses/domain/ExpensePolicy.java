package com.workzenhr.modules.expenses.domain;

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

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Reimbursement policy for one expense category (issue #115).
 *
 * <p>Limits are optional: a null monthly/annual limit means "no cap" for that
 * period. {@code receiptRequired} gates claim submission (a claim of that
 * category cannot be submitted without an uploaded receipt). Limits are
 * advisory at entry time (the claim wizard shows a warning) and are never a
 * hard rejection during approval.
 *
 * <p>Policies are tenant-wide per category. Grade/role-scoped limits from the
 * Zoho/Keka parity list are not modelled yet: an employee's grade is only
 * reachable through their designation inside the employees module, and no
 * foundation port exposes it.
 */
@Entity
@Table(
        name = "expense_policy",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_expense_policy_tenant_category", columnNames = {"tenant_id", "category"}),
        indexes = @Index(name = "idx_expense_policy_tenant", columnList = "tenant_id"))
public class ExpensePolicy {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "category", nullable = false, length = 32)
    private String category;

    @Column(name = "monthly_limit", precision = 14, scale = 2)
    private BigDecimal monthlyLimit;

    @Column(name = "annual_limit", precision = 14, scale = 2)
    private BigDecimal annualLimit;

    @Column(name = "receipt_required", nullable = false)
    private boolean receiptRequired;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public ExpensePolicy() {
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

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public BigDecimal getMonthlyLimit() {
        return monthlyLimit;
    }

    public void setMonthlyLimit(BigDecimal monthlyLimit) {
        this.monthlyLimit = monthlyLimit;
    }

    public BigDecimal getAnnualLimit() {
        return annualLimit;
    }

    public void setAnnualLimit(BigDecimal annualLimit) {
        this.annualLimit = annualLimit;
    }

    public boolean isReceiptRequired() {
        return receiptRequired;
    }

    public void setReceiptRequired(boolean receiptRequired) {
        this.receiptRequired = receiptRequired;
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
