package com.workzenhr.modules.lifecycle.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

/**
 * Port of Prisma {@code ExitRecord} (D:\hrms\prisma\schema.prisma).
 * {@code employeeId} is a scalar FK (employees module boundary).
 * {@code settlement} is the Prisma {@code String?} JSON column holding the
 * Full & Final breakdown (see ExitSettlementDto) — kept as TEXT here;
 * structured settlement storage is a payroll-module decision (docs TODO).
 * noticeDate / lastWorkingDate are Prisma String YYYY-MM-DD columns.
 */
@Entity
@Table(name = "exit_record",
       indexes = @Index(name = "idx_exit_record_tenant_status", columnList = "tenant_id, status"),
       uniqueConstraints = @UniqueConstraint(name = "uq_exit_record_tenant_employee_lwd",
                                             columnNames = {"tenant_id", "employee_id", "last_working_date"}))
public class ExitRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @Column(name = "tenant_id", length = 64, nullable = false)
    private String tenantId;

    @Column(name = "employee_id", length = 64, nullable = false)
    private String employeeId;

    /** RESIGNATION | TERMINATION | CONTRACT_END | RETIREMENT */
    @Column(name = "type", length = 32, nullable = false)
    private String type = "RESIGNATION";

    @Column(name = "reason", length = 1000, nullable = false)
    private String reason;

    /** YYYY-MM-DD */
    @Column(name = "notice_date", length = 16, nullable = false)
    private String noticeDate;

    /** YYYY-MM-DD */
    @Column(name = "last_working_date", length = 16, nullable = false)
    private String lastWorkingDate;

    /** INITIATED | IN_PROGRESS | SETTLED | CANCELLED */
    @Column(name = "status", length = 32, nullable = false)
    private String status = "INITIATED";

    /** JSON string: Full & Final component breakdown, null until settled. */
    @Column(name = "settlement", columnDefinition = "TEXT")
    private String settlement;

    @Column(name = "initiated_by", length = 255, nullable = false)
    private String initiatedBy;

    @Column(name = "initiated_at", nullable = false)
    private Instant initiatedAt;

    @Column(name = "settled_at")
    private Instant settledAt;

    @Column(name = "settled_by", length = 255)
    private String settledBy;

    @Column(name = "notes", length = 2000)
    private String notes;

    /** ExitFlowConfig id whose clearance steps seeded this exit's checklist (null = template checklist). */
    @Column(name = "flow_id", length = 64)
    private String flowId;

    @PrePersist
    void onCreate() {
        if (initiatedAt == null) {
            initiatedAt = Instant.now();
        }
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getEmployeeId() { return employeeId; }
    public void setEmployeeId(String employeeId) { this.employeeId = employeeId; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getNoticeDate() { return noticeDate; }
    public void setNoticeDate(String noticeDate) { this.noticeDate = noticeDate; }
    public String getLastWorkingDate() { return lastWorkingDate; }
    public void setLastWorkingDate(String lastWorkingDate) { this.lastWorkingDate = lastWorkingDate; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getSettlement() { return settlement; }
    public void setSettlement(String settlement) { this.settlement = settlement; }
    public String getInitiatedBy() { return initiatedBy; }
    public void setInitiatedBy(String initiatedBy) { this.initiatedBy = initiatedBy; }
    public Instant getInitiatedAt() { return initiatedAt; }
    public void setInitiatedAt(Instant initiatedAt) { this.initiatedAt = initiatedAt; }
    public Instant getSettledAt() { return settledAt; }
    public void setSettledAt(Instant settledAt) { this.settledAt = settledAt; }
    public String getSettledBy() { return settledBy; }
    public void setSettledBy(String settledBy) { this.settledBy = settledBy; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public String getFlowId() { return flowId; }
    public void setFlowId(String flowId) { this.flowId = flowId; }
}
