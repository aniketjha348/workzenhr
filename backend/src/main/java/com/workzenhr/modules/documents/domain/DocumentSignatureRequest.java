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
 * Manual e-sign envelope for a document, a letter request or an offer
 * (issue #116). {@code status}: SENT | SIGNED | DECLINED | VOIDED. The
 * provider adapter is a port ({@code ESignatureProvider}); the manual
 * provider mints an envelope id and records state without calling an
 * external service, so the UI flow (send, signer list, signed-PDF return)
 * is complete before a DocuSign/Adobe/Zoho Sign adapter is plugged in.
 *
 * <p>{@code subjectType}/{@code subjectId} identify the record the envelope
 * belongs to; {@code documentId}, {@code letterRequestId} and
 * {@code offerId} are denormalized scalar references used for lookups
 * (no cross-module JPA relations). {@code signedDocumentId} links the
 * signed-PDF copy stored back in the documents register.
 */
@Entity
@Table(
        name = "document_signature_request",
        uniqueConstraints = {
            @UniqueConstraint(name = "uk_document_signature_request_tenant_id",
                    columnNames = {"tenant_id", "id"})
        },
        indexes = {
            @Index(name = "idx_document_signature_request_tenant_subject",
                    columnList = "tenant_id, subject_type, subject_id"),
            @Index(name = "idx_document_signature_request_tenant_status",
                    columnList = "tenant_id, status"),
            @Index(name = "idx_document_signature_request_tenant_letter",
                    columnList = "tenant_id, letter_request_id")
        })
public class DocumentSignatureRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 64)
    private String tenantId;

    /** DOCUMENT | LETTER_REQUEST | OFFER. */
    @Column(name = "subject_type", nullable = false, length = 32)
    private String subjectType;

    @Column(name = "subject_id", nullable = false, length = 255)
    private String subjectId;

    @Column(name = "document_id", length = 255)
    private String documentId;

    @Column(name = "letter_request_id", length = 36)
    private String letterRequestId;

    @Column(name = "offer_id", length = 64)
    private String offerId;

    @Column(name = "provider", nullable = false, length = 64)
    private String provider = "MANUAL";

    @Column(name = "envelope_id", nullable = false, length = 255)
    private String envelopeId;

    @Column(name = "status", nullable = false, length = 32)
    private String status = "SENT";

    @Column(name = "subject", nullable = false, length = 255)
    private String subject;

    @Column(name = "message", length = 1000)
    private String message;

    @Column(name = "created_by", length = 320)
    private String createdBy;

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "signed_document_id", length = 255)
    private String signedDocumentId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public DocumentSignatureRequest() {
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

    public String getSubjectType() {
        return subjectType;
    }

    public void setSubjectType(String subjectType) {
        this.subjectType = subjectType;
    }

    public String getSubjectId() {
        return subjectId;
    }

    public void setSubjectId(String subjectId) {
        this.subjectId = subjectId;
    }

    public String getDocumentId() {
        return documentId;
    }

    public void setDocumentId(String documentId) {
        this.documentId = documentId;
    }

    public String getLetterRequestId() {
        return letterRequestId;
    }

    public void setLetterRequestId(String letterRequestId) {
        this.letterRequestId = letterRequestId;
    }

    public String getOfferId() {
        return offerId;
    }

    public void setOfferId(String offerId) {
        this.offerId = offerId;
    }

    public String getProvider() {
        return provider;
    }

    public void setProvider(String provider) {
        this.provider = provider;
    }

    public String getEnvelopeId() {
        return envelopeId;
    }

    public void setEnvelopeId(String envelopeId) {
        this.envelopeId = envelopeId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getSubject() {
        return subject;
    }

    public void setSubject(String subject) {
        this.subject = subject;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    public Instant getSentAt() {
        return sentAt;
    }

    public void setSentAt(Instant sentAt) {
        this.sentAt = sentAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }

    public String getSignedDocumentId() {
        return signedDocumentId;
    }

    public void setSignedDocumentId(String signedDocumentId) {
        this.signedDocumentId = signedDocumentId;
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
