package com.workzenhr.modules.employees.application;

/**
 * Async key-rotation enqueue payload (round 3): BOTH fields are OPTIONAL.
 *
 * <p>The worker that later drains the job takes the real keys from its
 * environment ({@code workzenhr.custom-fields.rotation-old-key} /
 * {@code rotation-new-key} — see {@link CustomFieldService#startReEncryptAsync}
 * for the ops flow), so no keys are needed to enqueue. Callers MAY supply
 * {@code oldKeyBase64}/{@code newKeyBase64} (Base64 32-byte AES-256 keys,
 * same shape as the synchronous endpoint) to pin intent: supplied keys are
 * validated exactly like the synchronous endpoint (blank/malformed/
 * wrong-length → 400 naming the field) and only their SHA-256 fingerprints
 * are stored on the job row for audit. At drain time the environment keys
 * must hash to those fingerprints or the job FAILEDs with zero writes. The
 * keys themselves are never stored, logged or queued.
 *
 * <p>Supplying one key without the other is a 400 (the missing one is
 * reported as required, mirroring the synchronous endpoint). An absent body
 * ({@code null}) or an empty object enqueues a job with no fingerprints;
 * the worker stamps the fingerprints of the environment keys it actually
 * uses onto the row at drain time.
 */
public record CustomFieldReEncryptAsyncRequest(
        String oldKeyBase64,
        String newKeyBase64) {

    /** True when the caller pinned either key (both are then validated as a pair). */
    public boolean keysSupplied() {
        return oldKeyBase64 != null || newKeyBase64 != null;
    }
}
