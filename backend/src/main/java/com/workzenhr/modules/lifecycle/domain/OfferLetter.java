package com.workzenhr.modules.lifecycle.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Offer issued to a candidate (lifecycle-owned). {@code candidateRef} and
 * {@code employeeId} are scalar refs (recruitment/employees own those rows —
 * no cross-module JPA relation, per ArchUnit precedent).
 * {@code templateId} is the documents-owned {@code LetterTemplate} id stored
 * as a string, and {@code templateSnapshot} freezes name/kind/body at create
 * time via {@code LetterTemplateSnapshotPort} (or a caller-supplied snapshot);
 * actual letter rendering stays in the documents module — {@code
 * issuedLetterRequestId} links the documents-issued LetterRequest once that
 * flow runs. {@code responseTokenHash} is RESERVED for the future public
 * candidate-response endpoint: only its SHA-256 hash would be stored (email
 * verification precedent) and it is never set/exposed in this slice.
 *
 * <p>{@code esignStatus} is a status field ONLY for a future e-sign provider
 * adapter (DocuSign/Adobe/Zoho Sign webhook) — nothing here signs anything.
 * Statuses: DRAFT | SENT | ACCEPTED | DECLINED | EXPIRED | WITHDRAWN;
 * {@code supersedesId} links a regenerated offer to the row it replaces.</p>
 */
@Entity
@Table(name = "offer_letter",
       indexes = {
           @Index(name = "idx_offer_letter_tenant_status", columnList = "tenant_id, status"),
           @Index(name = "idx_offer_letter_tenant_candidate", columnList = "tenant_id, candidate_ref")
       })
public class OfferLetter {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @Column(name = "tenant_id", length = 64, nullable = false)
    private String tenantId;

    @Column(name = "candidate_ref", length = 255)
    private String candidateRef;

    @Column(name = "employee_id", length = 64)
    private String employeeId;

    @Column(name = "candidate_name", length = 255)
    private String candidateName;

    @Column(name = "candidate_email", length = 255)
    private String candidateEmail;

    @Column(name = "job_title", length = 255)
    private String jobTitle;

    @Column(name = "template_id", length = 255)
    private String templateId;

    @Column(name = "template_snapshot", columnDefinition = "TEXT")
    private String templateSnapshot;

    @Column(name = "issued_letter_request_id", length = 64)
    private String issuedLetterRequestId;

    @Column(name = "comp_summary", length = 1000)
    private String compSummary;

    @Column(name = "comp_detail", columnDefinition = "TEXT")
    private String compDetail;

    /** ANNUAL | MONTHLY | DAILY | HOURLY */
    @Column(name = "pay_schedule_type", length = 16, nullable = false)
    private String payScheduleType = "MONTHLY";

    @Column(name = "pay_schedule_amount", precision = 14, scale = 2)
    private BigDecimal payScheduleAmount;

    @Column(name = "currency", length = 8, nullable = false)
    private String currency = "INR";

    /** YYYY-MM-DD */
    @Column(name = "joining_date", length = 16)
    private String joiningDate;

    /** DRAFT | SENT | ACCEPTED | DECLINED | EXPIRED | WITHDRAWN */
    @Column(name = "status", length = 32, nullable = false)
    private String status = "DRAFT";

    /** NOT_REQUESTED | PENDING | SENT | SIGNED | DECLINED | EXPIRED (adapter-owned writes). */
    @Column(name = "esign_status", length = 32, nullable = false)
    private String esignStatus = "NOT_REQUESTED";

    /** E-sign envelope id from the provider adapter (V66); null until requested. */
    @Column(name = "esign_envelope_id", length = 255)
    private String esignEnvelopeId;

    /** Documents-register id of the returned signed PDF (V66); null until signed. */
    @Column(name = "esign_signed_document_id", length = 255)
    private String esignSignedDocumentId;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "responded_at")
    private Instant respondedAt;

    @Column(name = "responded_by", length = 255)
    private String respondedBy;

    @Column(name = "response_note", length = 1000)
    private String responseNote;

    /** Reserved for the future public candidate-response token; never exposed. */
    @Column(name = "response_token_hash", length = 64)
    private String responseTokenHash;

    @Column(name = "supersedes_id", length = 64)
    private String supersedesId;

    @Column(name = "created_by", length = 255)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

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

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getCandidateRef() { return candidateRef; }
    public void setCandidateRef(String candidateRef) { this.candidateRef = candidateRef; }
    public String getEmployeeId() { return employeeId; }
    public void setEmployeeId(String employeeId) { this.employeeId = employeeId; }
    public String getCandidateName() { return candidateName; }
    public void setCandidateName(String candidateName) { this.candidateName = candidateName; }
    public String getCandidateEmail() { return candidateEmail; }
    public void setCandidateEmail(String candidateEmail) { this.candidateEmail = candidateEmail; }
    public String getJobTitle() { return jobTitle; }
    public void setJobTitle(String jobTitle) { this.jobTitle = jobTitle; }
    public String getTemplateId() { return templateId; }
    public void setTemplateId(String templateId) { this.templateId = templateId; }
    public String getTemplateSnapshot() { return templateSnapshot; }
    public void setTemplateSnapshot(String templateSnapshot) { this.templateSnapshot = templateSnapshot; }
    public String getIssuedLetterRequestId() { return issuedLetterRequestId; }
    public void setIssuedLetterRequestId(String issuedLetterRequestId) { this.issuedLetterRequestId = issuedLetterRequestId; }
    public String getCompSummary() { return compSummary; }
    public void setCompSummary(String compSummary) { this.compSummary = compSummary; }
    public String getCompDetail() { return compDetail; }
    public void setCompDetail(String compDetail) { this.compDetail = compDetail; }
    public String getPayScheduleType() { return payScheduleType; }
    public void setPayScheduleType(String payScheduleType) { this.payScheduleType = payScheduleType; }
    public BigDecimal getPayScheduleAmount() { return payScheduleAmount; }
    public void setPayScheduleAmount(BigDecimal payScheduleAmount) { this.payScheduleAmount = payScheduleAmount; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public String getJoiningDate() { return joiningDate; }
    public void setJoiningDate(String joiningDate) { this.joiningDate = joiningDate; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getEsignStatus() { return esignStatus; }
    public void setEsignStatus(String esignStatus) { this.esignStatus = esignStatus; }
    public String getEsignEnvelopeId() { return esignEnvelopeId; }
    public void setEsignEnvelopeId(String esignEnvelopeId) { this.esignEnvelopeId = esignEnvelopeId; }
    public String getEsignSignedDocumentId() { return esignSignedDocumentId; }
    public void setEsignSignedDocumentId(String esignSignedDocumentId) { this.esignSignedDocumentId = esignSignedDocumentId; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
    public Instant getRespondedAt() { return respondedAt; }
    public void setRespondedAt(Instant respondedAt) { this.respondedAt = respondedAt; }
    public String getRespondedBy() { return respondedBy; }
    public void setRespondedBy(String respondedBy) { this.respondedBy = respondedBy; }
    public String getResponseNote() { return responseNote; }
    public void setResponseNote(String responseNote) { this.responseNote = responseNote; }
    public String getResponseTokenHash() { return responseTokenHash; }
    public void setResponseTokenHash(String responseTokenHash) { this.responseTokenHash = responseTokenHash; }
    public String getSupersedesId() { return supersedesId; }
    public void setSupersedesId(String supersedesId) { this.supersedesId = supersedesId; }
    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    public Instant getDeletedAt() { return deletedAt; }
    public void setDeletedAt(Instant deletedAt) { this.deletedAt = deletedAt; }
}
