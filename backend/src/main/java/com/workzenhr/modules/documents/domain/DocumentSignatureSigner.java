package com.workzenhr.modules.documents.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * One signer on a {@link DocumentSignatureRequest} (issue #116).
 * {@code status}: PENDING | SIGNED | DECLINED; {@code signerOrder} preserves
 * the requested signing order. The email is the identity the future provider
 * adapter delivers to; nothing is sent today (manual flow).
 */
@Entity
@Table(
        name = "document_signature_signer",
        indexes = {
            @Index(name = "idx_document_signature_signer_tenant_request",
                    columnList = "tenant_id, request_id, signer_order")
        })
public class DocumentSignatureSigner {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 64)
    private String tenantId;

    @Column(name = "request_id", nullable = false, length = 36)
    private String requestId;

    @Column(name = "signer_name", nullable = false, length = 255)
    private String signerName;

    @Column(name = "signer_email", nullable = false, length = 320)
    private String signerEmail;

    @Column(name = "signer_order", nullable = false)
    private Integer signerOrder;

    @Column(name = "status", nullable = false, length = 32)
    private String status = "PENDING";

    @Column(name = "signed_at")
    private Instant signedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public DocumentSignatureSigner() {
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

    public String getRequestId() {
        return requestId;
    }

    public void setRequestId(String requestId) {
        this.requestId = requestId;
    }

    public String getSignerName() {
        return signerName;
    }

    public void setSignerName(String signerName) {
        this.signerName = signerName;
    }

    public String getSignerEmail() {
        return signerEmail;
    }

    public void setSignerEmail(String signerEmail) {
        this.signerEmail = signerEmail;
    }

    public Integer getSignerOrder() {
        return signerOrder;
    }

    public void setSignerOrder(Integer signerOrder) {
        this.signerOrder = signerOrder;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Instant getSignedAt() {
        return signedAt;
    }

    public void setSignedAt(Instant signedAt) {
        this.signedAt = signedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
