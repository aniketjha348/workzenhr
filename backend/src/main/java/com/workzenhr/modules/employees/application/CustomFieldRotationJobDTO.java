package com.workzenhr.modules.employees.application;

import java.time.Instant;

/**
 * Async key-rotation job status (round 3, V36): the wire shape of one
 * {@code custom_field_rotation_job} row, returned by the enqueue endpoint
 * (202) and the status endpoint. Counts only — never values or keys.
 *
 * <p>{@code status} is {@code PENDING} (enqueued, not yet drained),
 * {@code RUNNING} (claimed by the in-flight drain transaction),
 * {@code DONE} (rotation pass completed; {@code failedCount} counts corrupt
 * ciphertexts skipped, see {@link CustomFieldReEncryptResultDTO}) or
 * {@code FAILED} (terminal, zero value writes; {@code errorSummary} carries
 * the reason, with no key/value material). {@code totalCount} is the number
 * of the tenant's value rows scanned; on a FAILED job caused by
 * absent/invalid/mismatched environment keys it stays 0.
 * {@code oldKeyFingerprint}/{@code newKeyFingerprint} are SHA-256 hex
 * fingerprints of the audited keys (or null until known), never the keys.
 */
public record CustomFieldRotationJobDTO(
        String id,
        String status,
        int totalCount,
        int rotatedCount,
        int failedCount,
        int plainSkipped,
        String oldKeyFingerprint,
        String newKeyFingerprint,
        String errorSummary,
        String createdBy,
        Instant createdAt,
        Instant startedAt,
        Instant finishedAt) {
}
