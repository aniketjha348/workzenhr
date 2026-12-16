package com.workzenhr.modules.leave.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Port of Prisma {@code LeaveLedgerEntry} (no {@code @@map} -&gt; snake_case):
 * append-only ledger, one row per balance mutation, so an employee's
 * balance history is fully reconstructable per type and leave year.
 * {@code employeeId}/{@code leaveTypeId}/{@code leaveRequestId} are plain
 * columns in Prisma (no relations), kept plain here too.
 * {@code bucket}: PENDING | USED | ENTITLED | CARRY_FORWARD.
 * {@code type}: REQUESTED | APPROVED | REJECTED | CANCELLED | ADJUSTED |
 * CARRY_FORWARD. {@code days} is the signed delta actually applied.
 */
@Entity
@Table(name = "leave_ledger_entry", indexes = {
        @Index(name = "idx_leave_ledger_tenant_emp_type_year_created",
                columnList = "tenant_id, employee_id, leave_type_id, year, created_at"),
        @Index(name = "idx_leave_ledger_tenant_request", columnList = "tenant_id, leave_request_id")
})
public class LeaveLedgerEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "employee_id", nullable = false)
    private String employeeId;

    @Column(name = "leave_type_id", nullable = false)
    private String leaveTypeId;

    @Column(name = "year", nullable = false)
    private Integer year;

    @Column(name = "bucket", nullable = false)
    private String bucket;

    @Column(name = "days", nullable = false, precision = 14, scale = 2)
    private BigDecimal days;

    @Column(name = "type", nullable = false)
    private String type;

    @Column(name = "balance_after", precision = 14, scale = 2)
    private BigDecimal balanceAfter;

    @Column(name = "leave_request_id")
    private String leaveRequestId;

    @Column(name = "note", columnDefinition = "text")
    private String note;

    @Column(name = "actor_email")
    private String actorEmail;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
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

    public Integer getYear() {
        return year;
    }

    public void setYear(Integer year) {
        this.year = year;
    }

    public String getBucket() {
        return bucket;
    }

    public void setBucket(String bucket) {
        this.bucket = bucket;
    }

    public BigDecimal getDays() {
        return days;
    }

    public void setDays(BigDecimal days) {
        this.days = days;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public BigDecimal getBalanceAfter() {
        return balanceAfter;
    }

    public void setBalanceAfter(BigDecimal balanceAfter) {
        this.balanceAfter = balanceAfter;
    }

    public String getLeaveRequestId() {
        return leaveRequestId;
    }

    public void setLeaveRequestId(String leaveRequestId) {
        this.leaveRequestId = leaveRequestId;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public String getActorEmail() {
        return actorEmail;
    }

    public void setActorEmail(String actorEmail) {
        this.actorEmail = actorEmail;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
