package com.workzenhr.modules.payroll.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;

/**
 * One contractor portal session (Wave U3; table
 * {@code payroll_contractor_session} from V32) — a short-lived (12h)
 * derivative of the long-lived contractor portal token (V25/V30).
 *
 * <p>HR's portal token stays the credential of record; presenting it to
 * the exchange endpoint mints a session and the raw session token is
 * returned exactly once ({@code ContractorSessionExchangeResponse}).
 * Only its SHA-256 hex digest is persisted ({@code tokenHash}, 64 chars),
 * mirroring {@code PayrollContractor.portalTokenHash}. The partial
 * unique index on {@code token_hash} WHERE {@code revokedAt IS NULL}
 * (V32) is the database backstop making the digest a safe global lookup
 * key; JPA cannot express it, hence no {@code @UniqueConstraint} here
 * (the V25/V30 precedents).</p>
 *
 * <p>All instants are {@code timestamptz} (the V30 portal-expiry
 * precedent): {@code expiresAt} is fixed at creation and never slides
 * (no renewal in this slice), {@code revokedAt} is set by logout or by
 * portal-token rotation, and {@code lastUsedAt} is a best-effort touch
 * on the session-authenticated payslip view. Multiple live sessions per
 * contractor are allowed.</p>
 */
@Entity
@Table(name = "payroll_contractor_session")
public class PayrollContractorSession {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id; // Prisma cuid

    @Column(name = "tenant_id")
    private String tenantId;

    /** Contractor the session belongs to; composite FK in V32. */
    @Column(name = "contractor_id")
    private String contractorId;

    /** SHA-256 hex digest (64 chars) of the raw session token; never serialised. */
    @Column(name = "token_hash", length = 64)
    private String tokenHash;

    /** Instant the session stops working (creation + 12h); never extended. */
    @Column(name = "expires_at")
    private OffsetDateTime expiresAt;

    /** Logout / portal-token-rotation instant; null = live (subject to expiry). */
    @Column(name = "revoked_at")
    private OffsetDateTime revokedAt;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    /** Best-effort last-use touch from the session payslip view; null until first use. */
    @Column(name = "last_used_at")
    private OffsetDateTime lastUsedAt;

    public PayrollContractorSession() {
    }

    public PayrollContractorSession(String id) {
        this.id = id;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }

    public String getContractorId() { return contractorId; }
    public void setContractorId(String contractorId) { this.contractorId = contractorId; }

    public String getTokenHash() { return tokenHash; }
    public void setTokenHash(String tokenHash) { this.tokenHash = tokenHash; }

    public OffsetDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(OffsetDateTime expiresAt) { this.expiresAt = expiresAt; }

    public OffsetDateTime getRevokedAt() { return revokedAt; }
    public void setRevokedAt(OffsetDateTime revokedAt) { this.revokedAt = revokedAt; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }

    public OffsetDateTime getLastUsedAt() { return lastUsedAt; }
    public void setLastUsedAt(OffsetDateTime lastUsedAt) { this.lastUsedAt = lastUsedAt; }
}
