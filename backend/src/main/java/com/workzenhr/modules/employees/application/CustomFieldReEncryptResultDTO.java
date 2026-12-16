package com.workzenhr.modules.employees.application;

/**
 * Key-rotation outcome counts (round 3); counts only, never values or keys.
 * {@code updated} = {@code enc:v1:} values re-encrypted under the new key;
 * {@code skippedPlain} = text values without the {@code enc:v1:} prefix left
 * untouched (legacy/plain values, including sensitive ones written before a
 * key was configured — rotation never encrypts plain values); {@code failed}
 * = {@code enc:v1:} values that did not decrypt under the supplied old key
 * (corrupt/tampered rows) and were left untouched. A wrong old key (zero
 * values decrypt) aborts the whole operation with 400 instead of returning
 * counts — see {@link CustomFieldService#reEncryptValues}.
 */
public record CustomFieldReEncryptResultDTO(
        int updated,
        int skippedPlain,
        int failed) {
}
