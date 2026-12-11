package com.workzenhr.modules.documents.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

/**
 * Prisma model {@code LetterRequest}. {@code status}: PENDING | APPROVED |
 * REJECTED | ISSUED. {@code employeeId} references the employees module and
 * {@code templateId} a {@link LetterTemplate}; both kept as scalar ids (no
 * cross-module JPA relation) — DTO enrichment (employeeName, templateName,
 * kind, requiresApproval) is resolved by the service implementation.
 * {@code decidedBy} holds the decider's actor email, as in TS.
 */
@Entity
@Table(
        name = "letter_request",
        uniqueConstraints = {
            @UniqueConstraint(name = "uk_letter_request_tenant_serial", columnNames = {"tenant_id", "serial_number"})
        },
        indexes = {
            @Index(name = "idx_letter_request_tenant_status", columnList = "tenant_id, status"),
            @Index(name = "idx_letter_request_tenant_employee", columnList = "tenant_id, employee_id")
        })
public class LetterRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 64)
    private String tenantId;

    @Column(name = "employee_id", nullable = false, length = 255)
    private String employeeId;

    @Column(name = "template_id", nullable = false, length = 255)
    private String templateId;

    @Column(name = "status", nullable = false, length = 64)
    private String status = "PENDING";

    @Column(name = "note", length = 1000)
    private String note;

    @Column(name = "decided_by", length = 320)
    private String decidedBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "review_note", length = 1000)
    private String reviewNote;

    /** Generated letter snapshot rendered at issue time. */
    @Column(name = "letter_body", columnDefinition = "TEXT")
    private String letterBody;

    @Column(name = "serial_number", length = 64)
    private String serialNumber;

    @Column(name = "issued_at")
    private Instant issuedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public LetterRequest() {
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

    public String getTemplateId() {
        return templateId;
    }

    public void setTemplateId(String templateId) {
        this.templateId = templateId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public String getDecidedBy() {
        return decidedBy;
    }

    public void setDecidedBy(String decidedBy) {
        this.decidedBy = decidedBy;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public void setDecidedAt(Instant decidedAt) {
        this.decidedAt = decidedAt;
    }

    public String getReviewNote() {
        return reviewNote;
    }

    public void setReviewNote(String reviewNote) {
        this.reviewNote = reviewNote;
    }

    public String getLetterBody() {
        return letterBody;
    }

    public void setLetterBody(String letterBody) {
        this.letterBody = letterBody;
    }

    public String getSerialNumber() {
        return serialNumber;
    }

    public void setSerialNumber(String serialNumber) {
        this.serialNumber = serialNumber;
    }

    public Instant getIssuedAt() {
        return issuedAt;
    }

    public void setIssuedAt(Instant issuedAt) {
        this.issuedAt = issuedAt;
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
