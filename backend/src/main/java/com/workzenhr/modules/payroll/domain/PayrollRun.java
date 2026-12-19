package com.workzenhr.modules.payroll.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One payroll run. Period uniqueness is NOT declared here since Wave R1
 * (V19): the V1 unique {@code (tenant_id, period_month, period_year)} is
 * dropped and replaced by the partial unique index
 * {@code (tenant_id, period_month, period_year, coalesce(pay_group_id,''))}
 * {@code WHERE run_type='REGULAR'} plus the service duplicate guard --
 * JPA cannot express partial indexes (see {@link PayrollArrearsLine}).
 */
@Entity
@Table(name = "payroll_runs")
public class PayrollRun {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id; // Prisma cuid

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "period_month")
    private Integer periodMonth;

    @Column(name = "period_year")
    private Integer periodYear;

    /**
     * Wave R1 (V19): REGULAR | OFF_CYCLE | BONUS | FINAL_SETTLEMENT.
     * Default REGULAR keeps pre-V19 construction byte-identical; only
     * REGULAR runs are duplicate-guarded per period+pay-group (V19
     * partial unique index + service guard).
     */
    @Column(name = "run_type")
    private String runType = "REGULAR";

    /** Wave R1 (V19): nullable pay-group scope; null = whole-tenant run (composite FK in V19). */
    @Column(name = "pay_group_id")
    private String payGroupId;

    @Column(name = "status")
    private String status;

    @Column(name = "compute_status")
    private String computeStatus;

    @Column(name = "last_compute_error")
    private String lastComputeError;

    @Column(name = "computed_at")
    private LocalDateTime computedAt;

    @Column(name = "working_days")
    private Integer workingDays;

    @Column(name = "notes")
    private String notes;

    @Column(name = "processed_by")
    private String processedBy;

    @Column(name = "processed_at")
    private LocalDateTime processedAt;

    @Column(name = "approved_by")
    private String approvedBy;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    /** JSON array of negative-net employee ids the approver consented to (audit P0 #5); null when none. */
    @Column(name = "negative_net_consent")
    private String negativeNetConsent;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    /** Wave AC: lock stamp - a PAID run becomes LOCKED (terminal). */
    @Column(name = "locked_at")
    private LocalDateTime lockedAt;

    @Column(name = "locked_by")
    private String lockedBy;

    /** Wave AC: reversal stamp - a PAID run becomes REVERSED (loans reverted). */
    @Column(name = "reversed_at")
    private LocalDateTime reversedAt;

    @Column(name = "reversed_by")
    private String reversedBy;

    @Column(name = "reversal_reason")
    private String reversalReason;

    @Column(name = "total_gross", precision = 14, scale = 2)
    private BigDecimal totalGross;

    @Column(name = "total_deductions", precision = 14, scale = 2)
    private BigDecimal totalDeductions;

    @Column(name = "total_tds", precision = 14, scale = 2)
    private BigDecimal totalTds;

    @Column(name = "total_net", precision = 14, scale = 2)
    private BigDecimal totalNet;

    @Column(name = "employer_cost", precision = 14, scale = 2)
    private BigDecimal employerCost;

    @Column(name = "employee_count")
    private Integer employeeCount;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public PayrollRun() {
    }

    public PayrollRun(String id) {
        this.id = id;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }

    public Integer getPeriodMonth() { return periodMonth; }
    public void setPeriodMonth(Integer periodMonth) { this.periodMonth = periodMonth; }

    public Integer getPeriodYear() { return periodYear; }
    public void setPeriodYear(Integer periodYear) { this.periodYear = periodYear; }

    public String getRunType() { return runType; }
    public void setRunType(String runType) { this.runType = runType; }

    public String getPayGroupId() { return payGroupId; }
    public void setPayGroupId(String payGroupId) { this.payGroupId = payGroupId; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getComputeStatus() { return computeStatus; }
    public void setComputeStatus(String computeStatus) { this.computeStatus = computeStatus; }

    public String getLastComputeError() { return lastComputeError; }
    public void setLastComputeError(String lastComputeError) { this.lastComputeError = lastComputeError; }

    public LocalDateTime getComputedAt() { return computedAt; }
    public void setComputedAt(LocalDateTime computedAt) { this.computedAt = computedAt; }

    public Integer getWorkingDays() { return workingDays; }
    public void setWorkingDays(Integer workingDays) { this.workingDays = workingDays; }

    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }

    public String getProcessedBy() { return processedBy; }
    public void setProcessedBy(String processedBy) { this.processedBy = processedBy; }

    public LocalDateTime getProcessedAt() { return processedAt; }
    public void setProcessedAt(LocalDateTime processedAt) { this.processedAt = processedAt; }

    public String getApprovedBy() { return approvedBy; }
    public void setApprovedBy(String approvedBy) { this.approvedBy = approvedBy; }

    public LocalDateTime getApprovedAt() { return approvedAt; }
    public void setApprovedAt(LocalDateTime approvedAt) { this.approvedAt = approvedAt; }

    public String getNegativeNetConsent() { return negativeNetConsent; }
    public void setNegativeNetConsent(String negativeNetConsent) { this.negativeNetConsent = negativeNetConsent; }

    public LocalDateTime getPaidAt() { return paidAt; }
    public void setPaidAt(LocalDateTime paidAt) { this.paidAt = paidAt; }

    public LocalDateTime getLockedAt() { return lockedAt; }
    public void setLockedAt(LocalDateTime lockedAt) { this.lockedAt = lockedAt; }

    public String getLockedBy() { return lockedBy; }
    public void setLockedBy(String lockedBy) { this.lockedBy = lockedBy; }

    public LocalDateTime getReversedAt() { return reversedAt; }
    public void setReversedAt(LocalDateTime reversedAt) { this.reversedAt = reversedAt; }

    public String getReversedBy() { return reversedBy; }
    public void setReversedBy(String reversedBy) { this.reversedBy = reversedBy; }

    public String getReversalReason() { return reversalReason; }
    public void setReversalReason(String reversalReason) { this.reversalReason = reversalReason; }

    public BigDecimal getTotalGross() { return totalGross; }
    public void setTotalGross(BigDecimal totalGross) { this.totalGross = totalGross; }

    public BigDecimal getTotalDeductions() { return totalDeductions; }
    public void setTotalDeductions(BigDecimal totalDeductions) { this.totalDeductions = totalDeductions; }

    public BigDecimal getTotalTds() { return totalTds; }
    public void setTotalTds(BigDecimal totalTds) { this.totalTds = totalTds; }

    public BigDecimal getTotalNet() { return totalNet; }
    public void setTotalNet(BigDecimal totalNet) { this.totalNet = totalNet; }

    public BigDecimal getEmployerCost() { return employerCost; }
    public void setEmployerCost(BigDecimal employerCost) { this.employerCost = employerCost; }

    public Integer getEmployeeCount() { return employeeCount; }
    public void setEmployeeCount(Integer employeeCount) { this.employeeCount = employeeCount; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
