package com.workzenhr.modules.employees.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * ESS-raised profile change request (issue #108): the employee proposes edits
 * to self-maintained profile fields, HR approves or rejects. {@code
 * changesJson} is the JSON object of field -> proposed value; the field
 * whitelist and value validation live in the service. PENDING requests may
 * have a materialised approval chain in the approvals-owned
 * {@code approval_step} table (entity type
 * {@code EMPLOYEE_PROFILE_CHANGE_REQUEST}); the final write-back to
 * {@link Employee} happens only on APPROVED, in this module.
 */
@Entity
@Table(name = "employee_profile_change_request")
public class EmployeeProfileChangeRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", length = 255, nullable = false)
    private String id;

    @Column(name = "tenant_id", length = 255, nullable = false)
    private String tenantId;

    @Column(name = "employee_id", length = 255, nullable = false)
    private String employeeId;

    @Column(name = "requested_by_user_id", length = 255)
    private String requestedByUserId;

    @Column(name = "requested_by_email", length = 255)
    private String requestedByEmail;

    @Column(name = "changes_json", columnDefinition = "TEXT", nullable = false)
    private String changesJson;

    @Column(name = "note", length = 1000)
    private String note;

    /** PENDING | APPROVED | REJECTED | CANCELLED (Prisma-style String, CHECKed in SQL). */
    @Column(name = "status", length = 32, nullable = false)
    private String status = "PENDING";

    @Column(name = "decided_by_email", length = 255)
    private String decidedByEmail;

    @Column(name = "decision_note", length = 1000)
    private String decisionNote;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    public EmployeeProfileChangeRequest() {
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getEmployeeId() { return employeeId; }
    public void setEmployeeId(String employeeId) { this.employeeId = employeeId; }
    public String getRequestedByUserId() { return requestedByUserId; }
    public void setRequestedByUserId(String requestedByUserId) { this.requestedByUserId = requestedByUserId; }
    public String getRequestedByEmail() { return requestedByEmail; }
    public void setRequestedByEmail(String requestedByEmail) { this.requestedByEmail = requestedByEmail; }
    public String getChangesJson() { return changesJson; }
    public void setChangesJson(String changesJson) { this.changesJson = changesJson; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getDecidedByEmail() { return decidedByEmail; }
    public void setDecidedByEmail(String decidedByEmail) { this.decidedByEmail = decidedByEmail; }
    public String getDecisionNote() { return decisionNote; }
    public void setDecisionNote(String decisionNote) { this.decisionNote = decisionNote; }
    public Instant getDecidedAt() { return decidedAt; }
    public void setDecidedAt(Instant decidedAt) { this.decidedAt = decidedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
