package com.workzenhr.modules.leave.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Port of Prisma {@code LeaveRequest} (no {@code @@map} -&gt; snake_case).
 * {@code employee} relation is intentionally NOT mapped here: Employee lives
 * in another module; {@code employeeId} stays a plain tenant-scoped column
 * (cross-module TODO, see docs/modules/leave.md).
 * {@code startDate}/{@code endDate} are Prisma {@code String} YYYY-MM-DD
 * values, kept as String so range comparisons match TS semantics exactly.
 */
@Entity
@Table(name = "leave_request", indexes = {
        @Index(name = "idx_leave_request_tenant_status", columnList = "tenant_id, status"),
        @Index(name = "idx_leave_request_tenant_employee", columnList = "tenant_id, employee_id"),
        @Index(name = "idx_leave_request_tenant_start", columnList = "tenant_id, start_date"),
        @Index(name = "idx_leave_request_tenant_status_created", columnList = "tenant_id, status, created_at"),
        @Index(name = "idx_leave_request_tenant_emp_status_range",
                columnList = "tenant_id, employee_id, status, start_date, end_date")
})
public class LeaveRequest {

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

    @Column(name = "start_date", nullable = false)
    private String startDate;

    @Column(name = "end_date", nullable = false)
    private String endDate;

    /**
     * Leave days actually debited (fractional since V16 for half-day: 0.5),
     * server-counted under the type's sandwich policy.
     */
    @Column(name = "days", nullable = false, precision = 14, scale = 2)
    private BigDecimal days;

    /** V16: true = half-day request (single working day, debits 0.5). */
    @Column(name = "half_day", nullable = false)
    private Boolean halfDay = false;

    /** V64: AM | PM for a half-day request (descriptive; null on legacy/whole-day rows). */
    @Column(name = "half_day_session")
    private String halfDaySession;

    /** V64: supporting-document reference/description (required past the type threshold). */
    @Column(name = "document_note", columnDefinition = "text")
    private String documentNote;

    @Column(name = "reason", nullable = false, columnDefinition = "text")
    private String reason;

    /** PENDING | APPROVED | REJECTED | CANCELLED. */
    @Column(name = "status", nullable = false)
    private String status = "PENDING";

    @Column(name = "reviewer_email")
    private String reviewerEmail;

    @Column(name = "review_note", columnDefinition = "text")
    private String reviewNote;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Per-leave-year split of this request (Prisma onDelete: Cascade). */
    @OneToMany(mappedBy = "leaveRequest", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<LeaveRequestSegment> segments = new ArrayList<>();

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

    public LeaveType getLeaveType() {
        return leaveType;
    }

    public void setLeaveType(LeaveType leaveType) {
        this.leaveType = leaveType;
        if (leaveType != null) {
            this.leaveTypeId = leaveType.getId();
        }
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

    public BigDecimal getDays() {
        return days;
    }

    public void setDays(BigDecimal days) {
        this.days = days;
    }

    public Boolean getHalfDay() {
        return halfDay;
    }

    public void setHalfDay(Boolean halfDay) {
        this.halfDay = halfDay;
    }

    public String getHalfDaySession() {
        return halfDaySession;
    }

    public void setHalfDaySession(String halfDaySession) {
        this.halfDaySession = halfDaySession;
    }

    public String getDocumentNote() {
        return documentNote;
    }

    public void setDocumentNote(String documentNote) {
        this.documentNote = documentNote;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getReviewerEmail() {
        return reviewerEmail;
    }

    public void setReviewerEmail(String reviewerEmail) {
        this.reviewerEmail = reviewerEmail;
    }

    public String getReviewNote() {
        return reviewNote;
    }

    public void setReviewNote(String reviewNote) {
        this.reviewNote = reviewNote;
    }

    public Instant getReviewedAt() {
        return reviewedAt;
    }

    public void setReviewedAt(Instant reviewedAt) {
        this.reviewedAt = reviewedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public List<LeaveRequestSegment> getSegments() {
        return segments;
    }

    public void setSegments(List<LeaveRequestSegment> segments) {
        this.segments = segments;
    }
}
