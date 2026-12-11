package com.workzenhr.modules.employees.application;

import java.util.List;

/**
 * Employee-scoped custom fields (V24, v1 foundation; round 3 adds section
 * grouping, plan-tier quota and key rotation).
 *
 * <p>Definitions are tenant-owned: {@code entityType} is always
 * {@code EMPLOYEE} in this version (the DB CHECK enforces it). Definition
 * CRUD is tenant-scoped; field keys are unique per (tenant, entity) among
 * non-deleted definitions. Delete is soft. A definition may carry an
 * optional {@code section} grouping label (V33, trimmed, max 255; blank =
 * none): null means no explicit section and clients fall back to a default
 * "Details" heading. Patch semantics follow this service's existing rule
 * ({@code null} = unchanged for every field); because a record patch cannot
 * distinguish "absent" from "explicit null", clearing {@code section} uses
 * an explicit blank string ({@code ""} = clear to null).
 *
 * <p>Values are nested under an employee: the employee must resolve inside
 * the caller's tenant (otherwise 404), and only active definitions are
 * listed/editable on the employee view (values of since-deactivated or
 * soft-deleted definitions are preserved but hidden). PUT is a partial
 * upsert keyed by {@code fieldKey}; a {@code null} (or blank-string) entry
 * clears the value by deleting its row. Required-field semantics:
 * <ul>
 *   <li>Explicitly clearing a required field is always rejected (400).</li>
 *   <li>First save: if the employee currently has no values at all and a PUT
 *       introduces at least one value, every active required definition must
 *       be supplied with a value in that same PUT (400 otherwise, nothing
 *       persisted). A PUT against an employee with no values that only
 *       clears (or is empty) is a no-op.</li>
 *   <li>Subsequent PUTs are partial: missing required fields are not
 *       re-validated (records created before a required field was added are
 *       grandfathered).</li>
 * </ul>
 * Value lists keep the backend ordering ({@code sortOrder}, {@code fieldKey});
 * clients group consecutive/same-section rows by the DTO's {@code section}.
 *
 * <p>Sensitive values are masked on every read response (including the PUT
 * echo) unless the caller holds {@code employees:read_salary}: the value is
 * returned null with {@code masked=true}. Masking cannot be disabled per
 * request.
 *
 * <p>Encryption at rest (round 2): when
 * {@code workzenhr.custom-fields.encryption-key} is configured (Base64,
 * 32-byte AES-256 key), sensitive TEXT/TEXTAREA/SELECT values are stored
 * AES-256-GCM encrypted in {@code value_text} ({@code enc:v1:<base64>});
 * sensitive NUMBER/DATE/BOOLEAN values cannot be encrypted in their typed
 * columns and stay plain (masking still applies). Without a key, storage is
 * plain exactly as before and legacy plain values keep reading. See
 * {@code CustomFieldServiceImpl} for format, rotation and failure semantics.
 *
 * <p>Quota (round 3): the active-definition limit is plan-tiered via the
 * billing entitlement port's plan key ({@code enterprise} 500, every other
 * known/unknown/absent plan 100 — a documented static v1 map pending
 * billing-owned limits; see {@code CustomFieldServiceImpl}). Creating or
 * reactivating beyond the tenant's tier limit is a 409.
 *
 * <p>Reads are gated {@code employees:read} and writes
 * {@code employees:write} at the controller. Deferred beyond v1: forms
 * builder UI/layouts, tabular (repeating) sections, lookup and formula
 * fields, per-field encryption deviation for NUMBER/DATE/BOOLEAN values,
 * and other entity types.
 */
public interface CustomFieldService {

    List<CustomFieldDefDTO> listDefs(EmployeeActorContext ctx);

    CustomFieldDefDTO createDef(EmployeeActorContext ctx, CustomFieldDefCreateRequest request);

    CustomFieldDefDTO patchDef(EmployeeActorContext ctx, String defId, CustomFieldDefPatchRequest request);

    void deleteDef(EmployeeActorContext ctx, String defId);

    List<CustomFieldValueDTO> listValues(EmployeeActorContext ctx, String employeeId);

    List<CustomFieldValueDTO> putValues(EmployeeActorContext ctx, String employeeId, CustomFieldValuesRequest request);

    /**
     * Detail-embedding read (round 2): same DTO shape and masking/encryption
     * rules as {@link #listValues}, but for the employee-detail assembler,
     * which has already resolved the employee inside the tenant and computed
     * the caller's salary gate. Callers must not invoke this without that
     * prior resolution; masking here is driven solely by
     * {@code hasSalaryPermission}.
     */
    List<CustomFieldValueDTO> valuesForDetail(String tenantId, String employeeId, boolean hasSalaryPermission);

    /**
     * Tenant-wide key rotation (round 3): re-encrypts every {@code enc:v1:}
     * sensitive TEXT/TEXTAREA/SELECT value of the caller's tenant from the
     * supplied old key to the supplied new key, in one transaction. All
     * values are decrypted in memory first (bounded by the tenant's
     * custom-field value count); a wrong old key — zero values decrypt —
     * aborts with 400 and zero writes. Plain values are never encrypted by
     * rotation ({@code skippedPlain}); individually corrupt ciphertexts are
     * counted as {@code failed} and left untouched while the rest rotate.
     * Requires a currently configured encryption key (400 otherwise). The
     * new key is effective for this operation only: afterwards operations
     * MUST set {@code WORKZENHR_CUSTOM_FIELDS_ENCRYPTION_KEY} to the new key
     * and restart/redeploy. Counts only are logged/returned, never values
     * or keys.
     */
    CustomFieldReEncryptResultDTO reEncryptValues(EmployeeActorContext ctx, CustomFieldReEncryptRequest request);

    /**
     * Async variant of {@link #reEncryptValues} (round 3, V36): enqueues a
     * durable rotation job the {@code custom-fields-rotate} worker drains
     * later. The worker takes the real keys from its environment
     * ({@code workzenhr.custom-fields.rotation-old-key} /
     * {@code rotation-new-key}); ops flow: set BOTH env keys, enqueue,
     * wait for {@code DONE}, then set {@code
     * WORKZENHR_CUSTOM_FIELDS_ENCRYPTION_KEY} to the new key, restart, and
     * unset the rotation keys. Callers may pin fingerprints by supplying the
     * key pair (validated exactly like the synchronous endpoint; only
     * SHA-256 fingerprints are stored) - the drain then requires the
     * environment keys to match them or the job FAILs with zero writes.
     */
    CustomFieldRotationJobDTO startReEncryptAsync(EmployeeActorContext ctx,
                                                  CustomFieldReEncryptAsyncRequest request);

    /** One rotation job's status (counts only), tenant-scoped (404 foreign). */
    CustomFieldRotationJobDTO getRotationJob(EmployeeActorContext ctx, String jobId);

    /**
     * Worker entry point (daily-ops fans out per tenant): drains the oldest
     * PENDING rotation job of the tenant, or no-ops when none is due.
     * Pre-write failures (absent/mismatched environment keys, wrong old key)
     * mark the job terminal FAILED with an error summary and persist that
     * mark; failures while writing re-encrypted rows rethrow so the whole
     * transaction rolls back and the job stays PENDING for a later retry.
     */
    void runPendingRotationForTenant(String tenantId);
}
