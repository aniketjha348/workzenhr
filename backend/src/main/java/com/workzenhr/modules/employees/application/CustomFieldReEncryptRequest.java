package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.NotBlank;

/**
 * Key-rotation payload (round 3): re-encrypts every {@code enc:v1:}
 * sensitive TEXT/TEXTAREA/SELECT value of the caller's tenant from
 * {@code oldKeyBase64} to {@code newKeyBase64} (Base64 32-byte AES-256 keys,
 * same shape as {@code workzenhr.custom-fields.encryption-key}).
 *
 * <p>Both keys are secrets: they travel only in this request body, are never
 * logged or echoed, and the new key becomes effective for this operation
 * only — after a successful rotation operations MUST set
 * {@code WORKZENHR_CUSTOM_FIELDS_ENCRYPTION_KEY} to {@code newKeyBase64}
 * (and restart/redeploy) or rotated values read as masked null. See
 * {@link CustomFieldService#reEncryptValues}.
 */
public record CustomFieldReEncryptRequest(
        @NotBlank String oldKeyBase64,
        @NotBlank String newKeyBase64) {
}
