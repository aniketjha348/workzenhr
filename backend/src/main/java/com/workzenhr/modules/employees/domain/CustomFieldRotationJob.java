package com.workzenhr.modules.employees.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * One durable async key-rotation job (V36 {@code custom_field_rotation_job}):
 * the row created by {@code POST .../custom-fields/defs/re-encrypt-async}
 * and drained later by the {@code custom-fields-rotate} worker.
 *
 * <p>Keys are NEVER stored here — only the SHA-256 fingerprints (lowercase
 * hex of the decoded 32-byte key) of the keys the requester intended (when
 * supplied) or of the environment keys actually used (stamped at drain).
 * The worker reads the real keys from its environment
 * ({@code workzenhr.custom-fields.rotation-old-key} /
 * {@code rotation-new-key}) and verifies them against these fingerprints
 * before writing anything.
 *
 * <p>Counts mirror the synchronous rotation result: {@code totalCount} rows
 * scanned, {@code rotatedCount} re-encrypted, {@code failedCount} encrypted
 * values that did not decrypt (left untouched), {@code plainSkipped} plain
 * text values left untouched. {@code errorSummary} is set only on
 * {@link CustomFieldRotationJobStatus#FAILED} (no key/value material, ever).
 */
@Entity
@Table(name = "custom_field_rotation_job")
public class CustomFieldRotationJob {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", length = 255, nullable = false)
    private String id;

    @Column(name = "tenant_id", length = 255, nullable = false)
    private String tenantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 16, nullable = false)
    private CustomFieldRotationJobStatus status = CustomFieldRotationJobStatus.PENDING;

    @Column(name = "total_count", nullable = false)
    private int totalCount = 0;

    @Column(name = "rotated_count", nullable = false)
    private int rotatedCount = 0;

    @Column(name = "failed_count", nullable = false)
    private int failedCount = 0;

    @Column(name = "plain_skipped", nullable = false)
    private int plainSkipped = 0;

    /** SHA-256 hex fingerprint of the intended old key; audit only, never the key. */
    @Column(name = "old_key_fingerprint", length = 64)
    private String oldKeyFingerprint;

    /** SHA-256 hex fingerprint of the intended new key; audit only, never the key. */
    @Column(name = "new_key_fingerprint", length = 64)
    private String newKeyFingerprint;

    /** Terminal failure reason (FAILED only); never contains key/value material. */
    @Column(name = "error_summary", columnDefinition = "TEXT")
    private String errorSummary;

    /** Actor that enqueued the job (user id, falling back to email). */
    @Column(name = "created_by", length = 255)
    private String createdBy;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    public CustomFieldRotationJob() {
    }

    @PrePersist
    void onPrePersist() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
        if (status == null) {
            status = CustomFieldRotationJobStatus.PENDING;
        }
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public CustomFieldRotationJobStatus getStatus() { return status; }
    public void setStatus(CustomFieldRotationJobStatus status) { this.status = status; }
    public int getTotalCount() { return totalCount; }
    public void setTotalCount(int totalCount) { this.totalCount = totalCount; }
    public int getRotatedCount() { return rotatedCount; }
    public void setRotatedCount(int rotatedCount) { this.rotatedCount = rotatedCount; }
    public int getFailedCount() { return failedCount; }
    public void setFailedCount(int failedCount) { this.failedCount = failedCount; }
    public int getPlainSkipped() { return plainSkipped; }
    public void setPlainSkipped(int plainSkipped) { this.plainSkipped = plainSkipped; }
    public String getOldKeyFingerprint() { return oldKeyFingerprint; }
    public void setOldKeyFingerprint(String oldKeyFingerprint) { this.oldKeyFingerprint = oldKeyFingerprint; }
    public String getNewKeyFingerprint() { return newKeyFingerprint; }
    public void setNewKeyFingerprint(String newKeyFingerprint) { this.newKeyFingerprint = newKeyFingerprint; }
    public String getErrorSummary() { return errorSummary; }
    public void setErrorSummary(String errorSummary) { this.errorSummary = errorSummary; }
    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getStartedAt() { return startedAt; }
    public void setStartedAt(Instant startedAt) { this.startedAt = startedAt; }
    public Instant getFinishedAt() { return finishedAt; }
    public void setFinishedAt(Instant finishedAt) { this.finishedAt = finishedAt; }
}
