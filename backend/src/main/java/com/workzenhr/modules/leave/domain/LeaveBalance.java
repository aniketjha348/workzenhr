package com.workzenhr.modules.leave.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Port of Prisma {@code LeaveBalance} (no {@code @@map} -&gt; snake_case).
 * {@code employee} relation is NOT mapped (other module); {@code employeeId}
 * is a plain tenant-scoped column. {@code @@unique([tenantId, employeeId,
 * leaveTypeId, year])} carried over.
 * Note: stored {@code carriedForward} is always written 0 by the TS app;
 * the effective carry-forward allowance is computed read-time (see
 * LeaveBalanceService) and returned on the DTO, never stored.
 */
@Entity
@Table(name = "leave_balance",
        uniqueConstraints = @UniqueConstraint(name = "uq_leave_balance_tenant_emp_type_year",
                columnNames = {"tenant_id", "employee_id", "leave_type_id", "year"}))
public class LeaveBalance {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "employee_id", nullable = false)
    private String employeeId;

    @Column(name = "leave_type_id", nullable = false, insertable = false, updatable = false)
    private String leaveTypeId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "leave_type_id", nullable = false)
    private LeaveType leaveType;

    @Column(name = "year", nullable = false)
    private Integer year;

    @Column(name = "entitled", nullable = false, precision = 14, scale = 2)
    private BigDecimal entitled = BigDecimal.ZERO;

    /** Fractional since V16 (half-day leave debits 0.5). */
    @Column(name = "used", nullable = false, precision = 14, scale = 2)
    private BigDecimal used = BigDecimal.ZERO;

    /** Fractional since V16 (half-day reservations are 0.5). */
    @Column(name = "pending", nullable = false, precision = 14, scale = 2)
    private BigDecimal pending = BigDecimal.ZERO;

    @Column(name = "carried_forward", nullable = false, precision = 14, scale = 2)
    private BigDecimal carriedForward = BigDecimal.ZERO;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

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

    public String getLeaveTypeId() {
        return leaveTypeId;
    }

    public void setLeaveTypeId(String leaveTypeId) {
        this.leaveTypeId = leaveTypeId;
    }

    public LeaveType getLeaveType() {
        return leaveType;
    }

    public void setLeaveType(LeaveType leaveType) {
        this.leaveType = leaveType;
        if (leaveType != null) {
            this.leaveTypeId = leaveType.getId();
        }
    }

    public Integer getYear() {
        return year;
    }

    public void setYear(Integer year) {
        this.year = year;
    }

    public BigDecimal getEntitled() {
        return entitled;
    }

    public void setEntitled(BigDecimal entitled) {
        this.entitled = entitled;
    }

    public BigDecimal getUsed() {
        return used;
    }

    public void setUsed(BigDecimal used) {
        this.used = used;
    }

    public BigDecimal getPending() {
        return pending;
    }

    public void setPending(BigDecimal pending) {
        this.pending = pending;
    }

    public BigDecimal getCarriedForward() {
        return carriedForward;
    }

    public void setCarriedForward(BigDecimal carriedForward) {
        this.carriedForward = carriedForward;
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
