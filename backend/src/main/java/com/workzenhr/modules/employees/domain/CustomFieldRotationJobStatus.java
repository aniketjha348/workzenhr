package com.workzenhr.modules.employees.domain;

/**
 * Lifecycle of one {@code custom_field_rotation_job} row (V36).
 *
 * <p>{@link #PENDING} is the only state the drain scans for. {@link #RUNNING}
 * is the claim state held inside the one drain transaction (claim, decrypt-
 * all-first, write and terminal mark commit together — a crashed drain rolls
 * its claim back to PENDING rather than stranding the row RUNNING, the same
 * shape as the V26 workflow queue's PROCESSING, except rotation jobs are
 * never partially written). {@link #DONE} means the rotation pass completed
 * (per-row corrupt ciphertexts are counted in {@code failedCount}, not a job
 * failure). {@link #FAILED} is terminal: absent/invalid/mismatched
 * environment rotation keys, or an old key that decrypts nothing while
 * encrypted values exist — always with zero value writes.
 */
public enum CustomFieldRotationJobStatus {

    /** Enqueued by {@code POST .../re-encrypt-async}; not yet drained. */
    PENDING,

    /** Claimed by the current drain; rotation in flight (same transaction). */
    RUNNING,

    /** Rotation pass completed; counts recorded on the row. */
    DONE,

    /** Terminal failure before any value write; reason in {@code errorSummary}. */
    FAILED
}
