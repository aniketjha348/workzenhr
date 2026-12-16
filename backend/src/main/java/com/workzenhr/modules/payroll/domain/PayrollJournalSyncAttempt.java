package com.workzenhr.modules.payroll.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/**
 * One prepared Books-import payload for a posted payroll journal (slice W1;
 * table {@code payroll_journal_sync_attempt} from V34).
 *
 * <p>A row is written the first time a given payload (identified by the
 * SHA-256 hex {@code payloadHash} of the exact JSON string) is prepared
 * for a journal; re-preparing the identical payload finds the existing
 * row instead (unique {@code (tenant_id, journal_id, payload_hash)} in
 * V34) and the caller is told {@code alreadySynced}. {@code status} is
 * {@code PREPARED} only in this slice — the payload is handed to the
 * accountant / Books import, <b>no external HTTP call is made</b> and no
 * Books acceptance is claimed; a live API push is deferred pending
 * credentials. {@code payloadSummaryJson} holds totals/journal metadata
 * only: the full lines are reproducible from {@code payroll_journal_line}
 * for {@link #journalId} and are deliberately not duplicated here.
 *
 * <p>Regeneration of a journal deletes its sync attempts together with
 * the journal header/lines in the regenerating transaction (the V34
 * composite FK is restrict), so a reposted journal starts with a clean
 * sync log under its fresh id. No JPA association to
 * {@link PayrollJournal} (house style: composite-FK ids only).
 */
@Entity
@Table(name = "payroll_journal_sync_attempt")
public class PayrollJournalSyncAttempt {

    /** Only sync format written in this slice (V34 CHECK). */
    public static final String FORMAT_BOOKS_JSON = "BOOKS_JSON";

    /** Only status written in this slice (V34 CHECK): payload prepared, not pushed. */
    public static final String STATUS_PREPARED = "PREPARED";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id; // Prisma cuid

    @Column(name = "tenant_id")
    private String tenantId;

    /** Journal (original or reversal) this payload was prepared from; composite FK in V34. */
    @Column(name = "journal_id")
    private String journalId;

    @Column(name = "sync_format")
    private String syncFormat;

    @Column(name = "status")
    private String status;

    /** Lowercase hex SHA-256 (64 chars) of the exact payload JSON string. */
    @Column(name = "payload_hash", length = 64)
    private String payloadHash;

    /** Totals/journal metadata JSON (never full lines — see class javadoc). */
    @Column(name = "payload_summary_json", columnDefinition = "TEXT")
    private String payloadSummaryJson;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    public PayrollJournalSyncAttempt() {
    }

    public PayrollJournalSyncAttempt(String id) {
        this.id = id;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }

    public String getJournalId() { return journalId; }
    public void setJournalId(String journalId) { this.journalId = journalId; }

    public String getSyncFormat() { return syncFormat; }
    public void setSyncFormat(String syncFormat) { this.syncFormat = syncFormat; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getPayloadHash() { return payloadHash; }
    public void setPayloadHash(String payloadHash) { this.payloadHash = payloadHash; }

    public String getPayloadSummaryJson() { return payloadSummaryJson; }
    public void setPayloadSummaryJson(String payloadSummaryJson) { this.payloadSummaryJson = payloadSummaryJson; }

    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
