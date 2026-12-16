package com.workzenhr.modules.attendance.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * One-date shift change/swap request (V13): the requester asks for
 * {@code requestedShiftId} on {@code swapDate}, optionally by swapping with
 * {@code targetEmployeeId}. Approval materialises single-day EMPLOYEE
 * {@code ShiftAssignment} rows (see ShiftSwapServiceImpl); rejection changes
 * only this row. All relations are plain id columns (module boundary).
 */
@Entity
@Table(name = "shift_swap_request")
public class ShiftSwapRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "requester_employee_id", nullable = false)
    private String requesterEmployeeId;

    @Column(name = "target_employee_id")
    private String targetEmployeeId;

    @Column(name = "requested_shift_id")
    private String requestedShiftId;

    @Column(name = "swap_date", nullable = false)
    private LocalDate swapDate;

    @Column(name = "reason")
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private ShiftSwapStatus status = ShiftSwapStatus.PENDING;

    @Column(name = "approver_email")
    private String approverEmail;

    @Column(name = "review_note")
    private String reviewNote;

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public ShiftSwapRequest() {
    }

    public ShiftSwapRequest(String tenantId, String requesterEmployeeId, LocalDate swapDate) {
        this.tenantId = tenantId;
        this.requesterEmployeeId = requesterEmployeeId;
        this.swapDate = swapDate;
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

    public String getRequesterEmployeeId() {
        return requesterEmployeeId;
    }

    public void setRequesterEmployeeId(String requesterEmployeeId) {
        this.requesterEmployeeId = requesterEmployeeId;
    }

    public String getTargetEmployeeId() {
        return targetEmployeeId;
    }

    public void setTargetEmployeeId(String targetEmployeeId) {
        this.targetEmployeeId = targetEmployeeId;
    }

    public String getRequestedShiftId() {
        return requestedShiftId;
    }

    public void setRequestedShiftId(String requestedShiftId) {
        this.requestedShiftId = requestedShiftId;
    }

    public LocalDate getSwapDate() {
        return swapDate;
    }

    public void setSwapDate(LocalDate swapDate) {
        this.swapDate = swapDate;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public ShiftSwapStatus getStatus() {
        return status;
    }

    public void setStatus(ShiftSwapStatus status) {
        this.status = status;
    }

    public String getApproverEmail() {
        return approverEmail;
    }

    public void setApproverEmail(String approverEmail) {
        this.approverEmail = approverEmail;
    }

    public String getReviewNote() {
        return reviewNote;
    }

    public void setReviewNote(String reviewNote) {
        this.reviewNote = reviewNote;
    }

    public LocalDateTime getDecidedAt() {
        return decidedAt;
    }

    public void setDecidedAt(LocalDateTime decidedAt) {
        this.decidedAt = decidedAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
