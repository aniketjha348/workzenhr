package com.workzenhr.modules.employees.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.employees.domain.CustomFieldDef;
import com.workzenhr.modules.employees.domain.CustomFieldRotationJob;
import com.workzenhr.modules.employees.domain.CustomFieldRotationJobStatus;
import com.workzenhr.modules.employees.domain.CustomFieldValue;
import com.workzenhr.modules.employees.infrastructure.CustomFieldDefRepository;
import com.workzenhr.modules.employees.infrastructure.CustomFieldRotationJobRepository;
import com.workzenhr.modules.employees.infrastructure.CustomFieldValueRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import com.workzenhr.platform.tenant.TenantEntitlementPort;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Employee-scoped custom fields (V24): tenant-defined field definitions plus
 * per-employee typed values. Tenant always comes from the actor context; the
 * employee must resolve in-tenant before any value read/write (404, mirroring
 * the profile sections). See {@link CustomFieldService} for the contracts
 * (required semantics, clearing, masking).
 *
 * <p>Value type matrix (enforced here, per definition):
 * TEXT string trimmed max {@value #TEXT_MAX} chars; TEXTAREA string trimmed
 * max {@value #TEXTAREA_MAX} chars; NUMBER JSON number or numeric string,
 * stored {@code numeric(19,4)} half-up (max 15 integer digits); DATE
 * {@code YYYY-MM-DD} real calendar date; BOOLEAN JSON boolean or
 * {@code "true"}/{@code "false"}; SELECT string equal to one of the
 * definition's options. A {@code null} or blank-string entry clears.
 *
 * <p>Section grouping (round 3, V33): a definition may carry an optional
 * {@code section} label (trimmed, max {@value #SECTION_MAX} chars; blank =
 * none, stored null). Null means no explicit section — clients fall back to
 * a default "Details" heading. Patch follows this service's existing rule
 * ({@code null} = unchanged); clearing therefore uses an explicit blank
 * string ({@code ""} = clear to null). Ordering is unchanged
 * ({@code sortOrder}/{@code fieldKey} everywhere); clients group by section.
 *
 * <p>Encryption at rest (round 2): when {@code encryptionKey} is configured
 * (Base64 32-byte AES-256 key via {@code workzenhr.custom-fields.encryption-key}),
 * sensitive TEXT/TEXTAREA/SELECT values are stored in {@code value_text} as
 * {@code enc:v1:<base64(nonce(12) || ciphertext+tag)>} (AES/GCM/NoPadding,
 * fresh random 12-byte nonce per value, 128-bit tag). Reads decrypt for
 * salary-permitted callers; masked callers are masked <em>before</em> any
 * decryption attempt and never see ciphertext. Values without the
 * {@code enc:v1:} prefix are legacy plain values and read as-is, so enabling
 * a key needs no migration and removing it only affects values written while
 * it was present. Decryption tries the current key only; the deliberate
 * rotation path is {@link #reEncryptValues} (round 3). An authorized read whose
 * value fails to decrypt (tampered, wrong/removed key) logs a warning (no
 * value/key material) and returns the masking-style shape
 * {@code value=null, hasValue=true, masked=true} instead of failing the
 * whole page. <strong>Limitation:</strong> sensitive NUMBER/DATE/BOOLEAN
 * values cannot be encrypted in their typed columns and are stored plain
 * (masking still applies). <strong>Key loss is data loss</strong> for
 * encrypted values: without the exact key they are unreadable (masked null).
 * A plaintext sensitive value that literally starts with {@code enc:v1:}
 * written while encryption is disabled would be mistaken for ciphertext
 * after a key is enabled (accepted, documented collision).
 *
 * <p>Quota (plan-tiered, round 3): the active-definition limit comes from
 * the tenant's plan key via {@link TenantEntitlementPort} using the static
 * v1 map {@link #PLAN_TIER_ACTIVE_DEF_LIMITS} ({@code enterprise} 500; the
 * other known plan keys {@code starter}/{@code professional}/{@code business},
 * unknown/absent plans, a null legacy port, and lookup failures all fall
 * back to {@value #MAX_ACTIVE_DEFS_PER_TENANT}). This map is the documented
 * employees-side placeholder pending billing-owned per-plan limit fields —
 * no such field exists on {@code Plan}/{@code Entitlement} today (only seat
 * limits). Creating an active definition, or reactivating one via patch,
 * beyond the tenant's tier limit is 409 CONFLICT naming the current count
 * and the tier max; creating an inactive definition is not counted.
 *
 * <p>Key rotation (round 3, {@link #reEncryptValues}): decrypt-all-first
 * (in memory, bounded by the tenant's value count), then write — one
 * transaction. A wrong old key (zero values decrypt while encrypted values
 * exist) aborts 400 with zero writes; individually corrupt ciphertexts are
 * counted {@code failed} and skipped. The new key applies to this operation
 * only: operations must afterwards set
 * {@code WORKZENHR_CUSTOM_FIELDS_ENCRYPTION_KEY} to the new key and
 * restart/redeploy (until then rotated values read as masked null under the
 * still-configured old key). Rotation never encrypts plain values
 * ({@code skippedPlain}) and never touches NUMBER/DATE/BOOLEAN columns.
 * Only counts are logged — never values or key material.
 */
@Service
@Transactional
public class CustomFieldServiceImpl implements CustomFieldService {

    private static final Logger log = LoggerFactory.getLogger(CustomFieldServiceImpl.class);

    static final String ENTITY_EMPLOYEE = "EMPLOYEE";
    static final Set<String> FIELD_TYPES = Set.of("TEXT", "NUMBER", "DATE", "BOOLEAN", "SELECT", "TEXTAREA");
    static final int TEXT_MAX = 255;
    static final int TEXTAREA_MAX = 2000;
    static final int OPTION_MAX = 255;
    static final int MAX_VALUES_PER_PUT = 200;
    static final int SECTION_MAX = 255;

    /**
     * Default (non-enterprise) quota: max ACTIVE definitions per tenant.
     * Kept as the public constant for compatibility; the effective limit is
     * {@link #activeDefLimit(String)}.
     */
    public static final int MAX_ACTIVE_DEFS_PER_TENANT = 100;

    /** Enterprise-tier quota (round 3 static v1 map). */
    public static final int MAX_ACTIVE_DEFS_ENTERPRISE = 500;

    /**
     * Round-3 static plan-tier map (documented placeholder pending
     * billing-owned limit fields; {@code Plan}/{@code Entitlement} carry only
     * seat limits today). Keys are the codebase plan keys
     * ({@code starter}/{@code professional}/{@code business}/{@code enterprise},
     * cf. {@code ModuleCatalogServiceImpl} and the pricing plan data):
     * enterprise 500, every other known plan 100. Unknown/absent plan keys
     * fall back to {@link #MAX_ACTIVE_DEFS_PER_TENANT}.
     */
    static final Map<String, Integer> PLAN_TIER_ACTIVE_DEF_LIMITS = Map.of(
            "starter", MAX_ACTIVE_DEFS_PER_TENANT,
            "professional", MAX_ACTIVE_DEFS_PER_TENANT,
            "business", MAX_ACTIVE_DEFS_PER_TENANT,
            "enterprise", MAX_ACTIVE_DEFS_ENTERPRISE);

    static final String ENC_PREFIX = "enc:v1:";
    private static final int ENCRYPTION_KEY_BYTES = 32;
    private static final int GCM_NONCE_BYTES = 12;
    private static final int GCM_TAG_BITS = 128;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private static final Pattern FIELD_KEY_RE = Pattern.compile("^[a-z][a-z0-9_]{0,63}$");
    private static final BigDecimal NUMBER_LIMIT = new BigDecimal("1000000000000000");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final EmployeeRepository employeeRepository;
    private final CustomFieldDefRepository defRepository;
    private final CustomFieldValueRepository valueRepository;
    /** Async rotation jobs (V36); null on legacy constructions (async endpoint then 400s). */
    private final CustomFieldRotationJobRepository rotationJobRepository;

    /**
     * Billing entitlement lookup for the plan-tier quota; nullable on legacy
     * constructions (direct instantiation in tests/tools), where the quota
     * falls back to {@link #MAX_ACTIVE_DEFS_PER_TENANT}.
     */
    private final TenantEntitlementPort entitlementPort;

    /**
     * Raw config value (attendance-feed fail-closed precedent: a plain
     * {@code @Value} field, empty = disabled outside prod). Parsed eagerly in
     * {@link #initEncryptionKey()} so a malformed key fails startup fast
     * instead of surfacing on the first sensitive write. In the prod profile
     * a blank/absent key is rejected there instead of disabling encryption.
     */
    @Value("${workzenhr.custom-fields.encryption-key:}")
    private String encryptionKeyBase64;

    /**
     * Environment for prod-profile detection in {@link #initEncryptionKey()}
     * (canonical {@code getActiveProfiles()} — reflects activation from any
     * source: CLI arg, {@code SPRING_PROFILES_ACTIVE} env var, or property;
     * same injection {@code MailPortConfiguration} uses). Field-injected like
     * the {@code @Value} keys above, and {@code null} on direct constructions
     * in tests/tools, where the prod check simply does not apply — legacy
     * constructors and reflection-based test wiring keep working.
     */
    @Autowired(required = false)
    private Environment environment;

    /** Derived AES key; null when encryption is disabled (plain storage). */
    private SecretKeySpec encryptionKey;

    /**
     * Rotation keys the async drain uses (environment-sourced, never stored on
     * the job row). Empty = rotation jobs FAIL with a clear summary.
     */
    @Value("${workzenhr.custom-fields.rotation-old-key:}")
    private String rotationOldKeyBase64;

    @Value("${workzenhr.custom-fields.rotation-new-key:}")
    private String rotationNewKeyBase64;

    /** Legacy construction (no entitlement port): quota = default tier. */
    public CustomFieldServiceImpl(EmployeeRepository employeeRepository,
                                  CustomFieldDefRepository defRepository,
                                  CustomFieldValueRepository valueRepository) {
        this(employeeRepository, defRepository, valueRepository, null, null);
    }

    /** Spring construction: plan-tier quota via the billing entitlement port. */
    @Autowired
    public CustomFieldServiceImpl(EmployeeRepository employeeRepository,
                                  CustomFieldDefRepository defRepository,
                                  CustomFieldValueRepository valueRepository,
                                  TenantEntitlementPort entitlementPort,
                                  CustomFieldRotationJobRepository rotationJobRepository) {
        this.employeeRepository = employeeRepository;
        this.defRepository = defRepository;
        this.valueRepository = valueRepository;
        this.entitlementPort = entitlementPort;
        this.rotationJobRepository = rotationJobRepository;
    }

    /** Pre-V36 construction (tests): no rotation-job log; sync rotation still works. */
    public CustomFieldServiceImpl(EmployeeRepository employeeRepository,
                                  CustomFieldDefRepository defRepository,
                                  CustomFieldValueRepository valueRepository,
                                  TenantEntitlementPort entitlementPort) {
        this(employeeRepository, defRepository, valueRepository, entitlementPort, null);
    }

    /**
     * Eager key validation: present-but-invalid config fails startup fast.
     * In the prod profile a blank/absent key also fails startup rather than
     * silently disabling encryption — application-prod.yml already has no
     * placeholder fallback, but a present-but-empty env var resolves to ""
     * and would otherwise re-open that path on direct (non-compose) runs.
     * Outside prod, blank keeps the legacy meaning: encryption disabled.
     */
    @PostConstruct
    void initEncryptionKey() {
        if (prodProfileActive() && (encryptionKeyBase64 == null || encryptionKeyBase64.isBlank())) {
            throw new IllegalStateException(
                    "workzenhr.custom-fields.encryption-key must be set to a Base64-encoded 32-byte "
                            + "AES-256 key in the prod profile (WORKZENHR_CUSTOM_FIELDS_ENCRYPTION_KEY); "
                            + "refusing to store sensitive custom-field values as plaintext.");
        }
        this.encryptionKey = parseEncryptionKey(encryptionKeyBase64);
    }

    /** True only when this instance was Spring-wired with the {@code prod} profile active. */
    private boolean prodProfileActive() {
        return environment != null
                && Arrays.asList(environment.getActiveProfiles()).contains("prod");
    }

    /**
     * Test/programmatic key injection (same parse/validate path as startup):
     * blank disables encryption, a valid Base64 32-byte key enables it.
     *
     * @throws IllegalStateException if the key is present but not Base64 of 32 bytes
     */
    void setEncryptionKeyBase64(String base64Key) {
        this.encryptionKeyBase64 = base64Key;
        this.encryptionKey = parseEncryptionKey(base64Key);
    }

    boolean encryptionEnabled() {
        return encryptionKey != null;
    }

    private static SecretKeySpec parseEncryptionKey(String base64Key) {
        if (base64Key == null || base64Key.isBlank()) {
            return null;
        }
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(base64Key.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException(
                    "workzenhr.custom-fields.encryption-key is not valid Base64.", ex);
        }
        if (decoded.length != ENCRYPTION_KEY_BYTES) {
            throw new IllegalStateException(
                    "workzenhr.custom-fields.encryption-key must decode to 32 bytes (AES-256), got "
                            + decoded.length + " bytes.");
        }
        return new SecretKeySpec(decoded, "AES");
    }

    // ---- definitions ----

    @Override
    @Transactional(readOnly = true)
    public List<CustomFieldDefDTO> listDefs(EmployeeActorContext ctx) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        List<CustomFieldDefDTO> out = new ArrayList<>();
        for (CustomFieldDef def : nullSafe(defRepository
                .findByTenantIdAndEntityTypeAndDeletedAtIsNullOrderBySortOrderAscFieldKeyAsc(
                        tenantId, ENTITY_EMPLOYEE))) {
            out.add(toDefDTO(def));
        }
        return out;
    }

    @Override
    public CustomFieldDefDTO createDef(EmployeeActorContext ctx, CustomFieldDefCreateRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        if (request == null) {
            throw validation("Custom field details are required.");
        }
        String entityType = normalizeEntityType(request.entityType());
        String fieldKey = requireValidFieldKey(request.fieldKey());
        String label = requireLabel(request.label());
        String fieldType = requireValidFieldType(request.fieldType());
        List<String> options = validateOptions(fieldType, request.options());
        Integer sortOrder = requireSortOrder(request.sortOrder());
        String section = normalizeSection(request.section());
        if (defRepository.existsByTenantIdAndEntityTypeAndFieldKeyAndDeletedAtIsNull(
                tenantId, entityType, fieldKey)) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "A custom field with key \"" + fieldKey + "\" already exists.");
        }
        boolean willBeActive = request.active() == null || request.active();
        if (willBeActive) {
            requireActiveQuotaAvailable(tenantId);
        }
        CustomFieldDef row = new CustomFieldDef();
        row.setTenantId(tenantId);
        row.setEntityType(entityType);
        row.setFieldKey(fieldKey);
        row.setLabel(label);
        row.setFieldType(fieldType);
        row.setOptionsJson(encodeOptions(options));
        row.setRequired(Boolean.TRUE.equals(request.required()));
        row.setSensitive(Boolean.TRUE.equals(request.sensitive()));
        row.setSortOrder(sortOrder);
        row.setSection(section);
        row.setActive(request.active() == null || request.active());
        Instant now = Instant.now();
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        CustomFieldDef saved = defRepository.save(row);
        return toDefDTO(saved != null ? saved : row);
    }

    @Override
    public CustomFieldDefDTO patchDef(EmployeeActorContext ctx, String defId, CustomFieldDefPatchRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        CustomFieldDef row = requireDef(tenantId, defId);
        if (request == null) {
            throw validation("No changes supplied.");
        }
        requireImmutableUnchanged(row, request);
        // Section validated before any mutation (null = unchanged, "" = clear).
        String section = request.section() == null ? null : normalizeSection(request.section());
        // Reactivation (inactive -> active) consumes quota; patching
        // active=true on an already-active row is a no-op for the count.
        // Checked before any mutation so a rejected patch leaves the row clean.
        if (Boolean.TRUE.equals(request.active()) && !Boolean.TRUE.equals(row.getActive())) {
            requireActiveQuotaAvailable(tenantId);
        }
        if (request.label() != null) {
            row.setLabel(requireLabel(request.label()));
        }
        if (request.options() != null) {
            row.setOptionsJson(encodeOptions(validateOptions(row.getFieldType(), request.options())));
        }
        if (request.required() != null) {
            row.setRequired(request.required());
        }
        if (request.sensitive() != null) {
            row.setSensitive(request.sensitive());
        }
        if (request.sortOrder() != null) {
            row.setSortOrder(requireSortOrder(request.sortOrder()));
        }
        if (request.active() != null) {
            row.setActive(request.active());
        }
        if (request.section() != null) {
            row.setSection(section);
        }
        row.setUpdatedAt(Instant.now());
        CustomFieldDef saved = defRepository.save(row);
        return toDefDTO(saved != null ? saved : row);
    }

    @Override
    public void deleteDef(EmployeeActorContext ctx, String defId) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        CustomFieldDef row = requireDef(tenantId, defId);
        Instant now = Instant.now();
        row.setDeletedAt(now);
        row.setActive(Boolean.FALSE);
        row.setUpdatedAt(now);
        defRepository.save(row);
    }

    // ---- values ----

    @Override
    @Transactional(readOnly = true)
    public List<CustomFieldValueDTO> listValues(EmployeeActorContext ctx, String employeeId) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        requireEmployee(tenantId, employeeId);
        return joinValues(tenantId, employeeId, EmployeeMappingSupport.hasSalaryPermission(ctx));
    }

    @Override
    @Transactional(readOnly = true)
    public List<CustomFieldValueDTO> valuesForDetail(String tenantId, String employeeId,
                                                     boolean hasSalaryPermission) {
        // No employee re-check: the detail facade resolved the employee inside
        // this tenant before assembly (see CustomFieldService javadoc).
        return joinValues(tenantId, employeeId, hasSalaryPermission);
    }

    private List<CustomFieldValueDTO> joinValues(String tenantId, String employeeId,
                                                 boolean hasSalaryPermission) {
        return join(activeDefs(tenantId), valuesByDefId(tenantId, employeeId), hasSalaryPermission);
    }

    @Override
    public List<CustomFieldValueDTO> putValues(EmployeeActorContext ctx, String employeeId,
                                               CustomFieldValuesRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        requireEmployee(tenantId, employeeId);
        if (request == null || request.values() == null) {
            throw validation("Custom field values are required.");
        }
        if (request.values().size() > MAX_VALUES_PER_PUT) {
            throw validation("Too many custom field values in one request (max "
                    + MAX_VALUES_PER_PUT + ").");
        }
        List<CustomFieldDef> defs = activeDefs(tenantId);
        Map<String, CustomFieldDef> defsByKey = new HashMap<>();
        for (CustomFieldDef def : defs) {
            defsByKey.put(def.getFieldKey(), def);
        }
        // Phase 1: every supplied key must be a live, active definition.
        Map<String, CustomFieldDef> suppliedDefs = new LinkedHashMap<>();
        for (String fieldKey : request.values().keySet()) {
            CustomFieldDef def = fieldKey == null ? null : defsByKey.get(fieldKey.trim());
            if (def == null) {
                throw validation("Unknown custom field \"" + fieldKey + "\".");
            }
            suppliedDefs.put(def.getFieldKey(), def);
        }
        // Phase 2: parse + type-validate each supplied value; required fields
        // can never be explicitly cleared.
        Map<String, CustomFieldValue> merged = valuesByDefId(tenantId, employeeId);
        boolean employeeHasValues = !merged.isEmpty();
        Map<String, ParsedValue> parsedByKey = new LinkedHashMap<>();
        boolean introducesValue = false;
        for (Map.Entry<String, Object> entry : request.values().entrySet()) {
            CustomFieldDef def = suppliedDefs.get(entry.getKey().trim());
            ParsedValue parsed = parseValue(def, entry.getValue());
            if (parsed.clear && Boolean.TRUE.equals(def.getRequired())) {
                throw validation("Custom field \"" + def.getFieldKey()
                        + "\" is required and cannot be cleared.");
            }
            parsedByKey.put(def.getFieldKey(), parsed);
            introducesValue |= !parsed.clear;
        }
        // Phase 3: required-on-first-save. Only when the employee has no
        // values yet and this PUT introduces one must every active required
        // definition be supplied; later partial PUTs are grandfathered.
        if (!employeeHasValues && introducesValue) {
            for (CustomFieldDef def : defs) {
                if (Boolean.TRUE.equals(def.getRequired())) {
                    ParsedValue parsed = parsedByKey.get(def.getFieldKey());
                    if (parsed == null || parsed.clear) {
                        throw validation("Missing required custom field \""
                                + def.getFieldKey() + "\".");
                    }
                }
            }
        }
        // Phase 4: apply (upsert by (tenant, entity, employee, def); a clear
        // deletes the value row).
        Instant now = Instant.now();
        for (Map.Entry<String, ParsedValue> entry : parsedByKey.entrySet()) {
            CustomFieldDef def = suppliedDefs.get(entry.getKey());
            ParsedValue parsed = entry.getValue();
            CustomFieldValue existing = merged.get(def.getId());
            if (parsed.clear) {
                if (existing != null) {
                    valueRepository.delete(existing);
                    merged.remove(def.getId());
                }
                continue;
            }
            CustomFieldValue row = existing != null ? existing : new CustomFieldValue();
            if (existing == null) {
                row.setTenantId(tenantId);
                row.setEntityType(ENTITY_EMPLOYEE);
                row.setEntityId(employeeId);
                row.setFieldDefId(def.getId());
                row.setCreatedAt(now);
            }
            applyParsed(def, row, parsed);
            row.setUpdatedAt(now);
            CustomFieldValue saved = valueRepository.save(row);
            merged.put(def.getId(), saved != null ? saved : row);
        }
        return join(defs, merged, EmployeeMappingSupport.hasSalaryPermission(ctx));
    }

    // ---- key rotation (round 3) ----

    /**
     * Tenant-wide re-encryption from a supplied old key to a supplied new
     * key, in this service's transaction. Safety shape: the tenant's whole
     * value set is loaded and every {@code enc:v1:} value is decrypted (then
     * re-encrypted) <em>in memory first</em>; nothing is written until that
     * pass completes. If encrypted values exist but none decrypt, the old
     * key is wrong (GCM: a wrong key decrypts nothing) and the operation
     * aborts 400 with zero writes. Individually corrupt ciphertexts are
     * counted {@code failed} and left untouched. Plain text values are
     * counted {@code skippedPlain} and never encrypted by rotation. The
     * configured key is not mutated: the new key is effective only here —
     * operations must set {@code WORKZENHR_CUSTOM_FIELDS_ENCRYPTION_KEY} to
     * it and restart/redeploy afterwards. Memory is O(tenant value count),
     * the documented bound for this synchronous operator action. Only
     * counts are logged.
     */
    @Override
    public CustomFieldReEncryptResultDTO reEncryptValues(EmployeeActorContext ctx,
                                                         CustomFieldReEncryptRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        if (request == null) {
            throw validation("Encryption key rotation details are required.");
        }
        if (encryptionKey == null) {
            throw validation("Custom field encryption is not configured; key rotation "
                    + "requires a configured encryption key.");
        }
        SecretKeySpec oldKey = parseRotationKey(request.oldKeyBase64(), "oldKeyBase64");
        SecretKeySpec newKey = parseRotationKey(request.newKeyBase64(), "newKeyBase64");
        return rotateWithKeys(tenantId, oldKey, newKey);
    }

    /**
     * Shared rotation core (sync endpoint + async drain): the tenant's whole
     * value set is loaded and every {@code enc:v1:} value is decrypted (then
     * re-encrypted) <em>in memory first</em>; nothing is written until that
     * pass completes. If encrypted values exist but none decrypt, the old
     * key is wrong (GCM) and the operation aborts 400 with zero writes.
     * Individually corrupt ciphertexts are counted {@code failed} and left
     * untouched; plain values are {@code skippedPlain} and never encrypted.
     * Only counts are logged.
     */
    private CustomFieldReEncryptResultDTO rotateWithKeys(String tenantId, SecretKeySpec oldKey,
                                                         SecretKeySpec newKey) {
        List<CustomFieldValue> all = nullSafe(valueRepository
                .findByTenantIdAndEntityType(tenantId, ENTITY_EMPLOYEE));
        int skippedPlain = 0;
        int failed = 0;
        int encryptedCount = 0;
        // Phase 1 (in memory only): decrypt every enc:v1: value with the old
        // key and immediately re-encrypt the plaintext under the new key.
        List<CustomFieldValue> pendingRows = new ArrayList<>();
        List<String> pendingCiphertexts = new ArrayList<>();
        for (CustomFieldValue row : all) {
            String stored = row.getValueText();
            if (stored == null) {
                continue;
            }
            if (!stored.startsWith(ENC_PREFIX)) {
                skippedPlain++;
                continue;
            }
            encryptedCount++;
            try {
                String plaintext = decryptText(stored, oldKey);
                pendingRows.add(row);
                pendingCiphertexts.add(encryptText(plaintext, newKey));
            } catch (RuntimeException ex) {
                // Corrupt/tampered ciphertext (or truncated payload): skip
                // this row, keep going. No value/key material is logged.
                failed++;
            }
        }
        if (encryptedCount > 0 && pendingRows.isEmpty()) {
            // Wrong old key (or every ciphertext unreadable): abort before
            // any write, so the store is unchanged.
            throw validation("oldKeyBase64 does not decrypt any encrypted custom field "
                    + "values (wrong key, or all values unreadable); no values were changed.");
        }
        // Phase 2: write the re-encrypted values (same transaction — a
        // failure here rolls the whole rotation back).
        Instant now = Instant.now();
        int updated = 0;
        for (int i = 0; i < pendingRows.size(); i++) {
            CustomFieldValue row = pendingRows.get(i);
            row.setValueText(pendingCiphertexts.get(i));
            row.setUpdatedAt(now);
            valueRepository.save(row);
            updated++;
        }
        log.info("Custom field encryption key rotation completed: updated={}, skippedPlain={}, failed={}",
                updated, skippedPlain, failed);
        return new CustomFieldReEncryptResultDTO(updated, skippedPlain, failed);
    }

    @Override
    public CustomFieldRotationJobDTO startReEncryptAsync(EmployeeActorContext ctx,
                                                         CustomFieldReEncryptAsyncRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        if (rotationJobRepository == null) {
            throw validation("Async key rotation is not configured.");
        }
        String oldFingerprint = null;
        String newFingerprint = null;
        if (request != null && request.keysSupplied()) {
            // Pin intent: same validation as the sync endpoint; only the
            // SHA-256 fingerprints are stored, never the keys.
            SecretKeySpec oldKey = parseRotationKey(request.oldKeyBase64(), "oldKeyBase64");
            SecretKeySpec newKey = parseRotationKey(request.newKeyBase64(), "newKeyBase64");
            oldFingerprint = sha256Hex(oldKey.getEncoded());
            newFingerprint = sha256Hex(newKey.getEncoded());
        }
        CustomFieldRotationJob job = new CustomFieldRotationJob();
        job.setTenantId(tenantId);
        job.setCreatedBy(EmployeeMappingSupport.blankToNull(ctx == null ? null : ctx.actorEmail()));
        job.setCreatedAt(Instant.now());
        job.setStatus(CustomFieldRotationJobStatus.PENDING);
        job.setOldKeyFingerprint(oldFingerprint);
        job.setNewKeyFingerprint(newFingerprint);
        return toRotationDto(rotationJobRepository.save(job));
    }

    @Override
    public CustomFieldRotationJobDTO getRotationJob(EmployeeActorContext ctx, String jobId) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        if (rotationJobRepository == null) {
            throw validation("Async key rotation is not configured.");
        }
        String id = jobId == null ? null : jobId.trim();
        if (id == null || id.isEmpty()) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Rotation job not found.");
        }
        return toRotationDto(rotationJobRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404, "Rotation job not found.")));
    }

    @Override
    @Transactional
    public void runPendingRotationForTenant(String tenantId) {
        if (rotationJobRepository == null || tenantId == null || tenantId.isBlank()) {
            return;
        }
        String tenant = tenantId.trim();
        CustomFieldRotationJob job = rotationJobRepository
                .findFirstByTenantIdAndStatusOrderByCreatedAtAsc(tenant, CustomFieldRotationJobStatus.PENDING)
                .orElse(null);
        if (job == null) {
            return;
        }
        job.setStatus(CustomFieldRotationJobStatus.RUNNING);
        job.setStartedAt(Instant.now());
        rotationJobRepository.save(job);
        try {
            SecretKeySpec oldKey = parseRotationKey(rotationOldKeyBase64,
                    "workzenhr.custom-fields.rotation-old-key");
            SecretKeySpec newKey = parseRotationKey(rotationNewKeyBase64,
                    "workzenhr.custom-fields.rotation-new-key");
            String oldFingerprint = sha256Hex(oldKey.getEncoded());
            String newFingerprint = sha256Hex(newKey.getEncoded());
            boolean pinned = (job.getOldKeyFingerprint() != null
                    && !job.getOldKeyFingerprint().equals(oldFingerprint))
                    || (job.getNewKeyFingerprint() != null
                    && !job.getNewKeyFingerprint().equals(newFingerprint));
            if (pinned) {
                throw validation("Configured rotation keys do not match the fingerprints "
                        + "pinned at enqueue; no values were changed.");
            }
            job.setOldKeyFingerprint(oldFingerprint);
            job.setNewKeyFingerprint(newFingerprint);
            // Write-phase failures (RuntimeException other than the pre-write
            // BusinessException validation) propagate: the whole tx rolls
            // back, the job stays PENDING and retries on a later drain.
            CustomFieldReEncryptResultDTO result = rotateWithKeys(tenant, oldKey, newKey);
            job.setRotatedCount(result.updated());
            job.setPlainSkipped(result.skippedPlain());
            job.setFailedCount(result.failed());
            job.setTotalCount(result.updated() + result.skippedPlain() + result.failed());
            job.setStatus(CustomFieldRotationJobStatus.DONE);
        } catch (com.workzenhr.common.BusinessException ex) {
            // Pre-write refusal (absent/mismatched keys, wrong old key):
            // nothing was changed, so persisting the terminal FAILED mark
            // is safe and gives operators the reason.
            job.setStatus(CustomFieldRotationJobStatus.FAILED);
            job.setErrorSummary(truncate(ex.getMessage(), 500));
        } finally {
            if (job.getStatus() != CustomFieldRotationJobStatus.RUNNING) {
                job.setFinishedAt(Instant.now());
                rotationJobRepository.save(job);
            }
        }
    }

    private static CustomFieldRotationJobDTO toRotationDto(CustomFieldRotationJob job) {
        return new CustomFieldRotationJobDTO(job.getId(),
                job.getStatus() == null ? null : job.getStatus().name(),
                job.getTotalCount(), job.getRotatedCount(), job.getFailedCount(), job.getPlainSkipped(),
                job.getOldKeyFingerprint(), job.getNewKeyFingerprint(), job.getErrorSummary(),
                job.getCreatedBy(), job.getCreatedAt(), job.getStartedAt(), job.getFinishedAt());
    }

    private static String sha256Hex(byte[] value) {
        try {
            return java.util.HexFormat.of().formatHex(
                    java.security.MessageDigest.getInstance("SHA-256").digest(value));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }

    /** Body-key parsing for rotation: blank/malformed/wrong-length → 400 (no key material in messages). */
    private static SecretKeySpec parseRotationKey(String base64Key, String fieldName) {
        if (base64Key == null || base64Key.isBlank()) {
            throw validation(fieldName + " is required.");
        }
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(base64Key.trim());
        } catch (IllegalArgumentException ex) {
            throw validation(fieldName + " must be a Base64-encoded 32-byte key.");
        }
        if (decoded.length != ENCRYPTION_KEY_BYTES) {
            throw validation(fieldName + " must decode to 32 bytes (AES-256).");
        }
        return new SecretKeySpec(decoded, "AES");
    }

    // ---- value parsing / type validation ----

    private void applyParsed(CustomFieldDef def, CustomFieldValue row, ParsedValue parsed) {
        // Encryption at rest (round 2): only sensitive text-typed values, only
        // when a key is configured. NUMBER/DATE/BOOLEAN stay plain in their
        // typed columns (documented limitation; masking still applies).
        String storedText = parsed.text;
        if (storedText != null && encryptionKey != null && isSensitiveTextDef(def)) {
            storedText = encryptText(storedText);
        }
        row.setValueText(storedText);
        row.setValueNumber(parsed.number);
        row.setValueDate(parsed.date);
        row.setValueBool(parsed.bool);
    }

    private static boolean isSensitiveTextDef(CustomFieldDef def) {
        if (def == null || !Boolean.TRUE.equals(def.getSensitive()) || def.getFieldType() == null) {
            return false;
        }
        return switch (def.getFieldType()) {
            case "TEXT", "TEXTAREA", "SELECT" -> true;
            default -> false;
        };
    }

    private static boolean isTextTypedDef(CustomFieldDef def) {
        if (def == null || def.getFieldType() == null) {
            return false;
        }
        return switch (def.getFieldType()) {
            case "TEXT", "TEXTAREA", "SELECT" -> true;
            default -> false;
        };
    }

    private static ParsedValue parseValue(CustomFieldDef def, Object raw) {
        if (raw == null || (raw instanceof String s && s.isBlank())) {
            return ParsedValue.clearing();
        }
        String key = def.getFieldKey();
        switch (def.getFieldType() == null ? "" : def.getFieldType()) {
            case "TEXT": {
                String value = requireString(key, raw, "must be text.");
                String trimmed = value.trim();
                if (trimmed.length() > TEXT_MAX) {
                    throw invalidValue(key, "exceeds " + TEXT_MAX + " characters.");
                }
                return ParsedValue.ofText(trimmed);
            }
            case "TEXTAREA": {
                String value = requireString(key, raw, "must be text.");
                String trimmed = value.trim();
                if (trimmed.length() > TEXTAREA_MAX) {
                    throw invalidValue(key, "exceeds " + TEXTAREA_MAX + " characters.");
                }
                return ParsedValue.ofText(trimmed);
            }
            case "SELECT": {
                String value = requireString(key, raw, "must be text.");
                String trimmed = value.trim();
                List<String> options = decodeOptions(def.getOptionsJson());
                if (options == null || !options.contains(trimmed)) {
                    throw invalidValue(key, "is not one of the allowed options.");
                }
                return ParsedValue.ofText(trimmed);
            }
            case "NUMBER": {
                return ParsedValue.ofNumber(parseNumber(key, raw));
            }
            case "DATE": {
                String value = requireString(key, raw, "must be a real calendar date (YYYY-MM-DD).");
                String trimmed = value.trim();
                if (!EmployeeMappingSupport.isRealDate(trimmed)) {
                    throw invalidValue(key, "must be a real calendar date (YYYY-MM-DD).");
                }
                return ParsedValue.ofDate(LocalDate.parse(trimmed));
            }
            case "BOOLEAN": {
                if (raw instanceof Boolean b) {
                    return ParsedValue.ofBool(b);
                }
                if (raw instanceof String s) {
                    String trimmed = s.trim();
                    if (trimmed.equalsIgnoreCase("true")) {
                        return ParsedValue.ofBool(Boolean.TRUE);
                    }
                    if (trimmed.equalsIgnoreCase("false")) {
                        return ParsedValue.ofBool(Boolean.FALSE);
                    }
                }
                throw invalidValue(key, "must be true or false.");
            }
            default:
                throw invalidValue(key, "has an unsupported field type.");
        }
    }

    private static BigDecimal parseNumber(String fieldKey, Object raw) {
        BigDecimal value;
        if (raw instanceof BigDecimal bd) {
            value = bd;
        } else if (raw instanceof Number number) {
            if (number instanceof Double d && (d.isNaN() || d.isInfinite())) {
                throw invalidValue(fieldKey, "must be a number.");
            }
            if (number instanceof Float f && (f.isNaN() || f.isInfinite())) {
                throw invalidValue(fieldKey, "must be a number.");
            }
            try {
                value = new BigDecimal(number.toString());
            } catch (NumberFormatException ex) {
                throw invalidValue(fieldKey, "must be a number.");
            }
        } else if (raw instanceof String s) {
            try {
                value = new BigDecimal(s.trim());
            } catch (NumberFormatException ex) {
                throw invalidValue(fieldKey, "must be a number.");
            }
        } else {
            throw invalidValue(fieldKey, "must be a number.");
        }
        BigDecimal rounded = value.setScale(4, RoundingMode.HALF_UP);
        if (rounded.abs().compareTo(NUMBER_LIMIT) >= 0) {
            throw invalidValue(fieldKey,
                    "number is out of range (max 15 integer digits and 4 decimal places).");
        }
        return rounded;
    }

    private static String requireString(String fieldKey, Object raw, String detail) {
        if (!(raw instanceof String s)) {
            throw invalidValue(fieldKey, detail);
        }
        return s;
    }

    // ---- def validation helpers ----

    private static String normalizeEntityType(String entityType) {
        String value = EmployeeMappingSupport.blankToNull(entityType);
        if (value == null) {
            return ENTITY_EMPLOYEE;
        }
        String upper = value.toUpperCase(Locale.ROOT);
        if (!ENTITY_EMPLOYEE.equals(upper)) {
            throw validation("Only EMPLOYEE custom fields are supported in this version.");
        }
        return upper;
    }

    private static String requireValidFieldKey(String fieldKey) {
        String value = EmployeeMappingSupport.blankToNull(fieldKey);
        if (value == null || !FIELD_KEY_RE.matcher(value).matches()) {
            throw validation("Field key must match ^[a-z][a-z0-9_]*$ (max 64 characters).");
        }
        return value;
    }

    private static String requireLabel(String label) {
        String value = EmployeeMappingSupport.blankToNull(label);
        if (value == null) {
            throw validation("Label is required.");
        }
        if (value.length() > 255) {
            throw validation("Label must be at most 255 characters.");
        }
        return value;
    }

    private static String requireValidFieldType(String fieldType) {
        String value = EmployeeMappingSupport.blankToNull(fieldType);
        if (value == null) {
            throw validation("Field type is required.");
        }
        String upper = value.toUpperCase(Locale.ROOT);
        if (!FIELD_TYPES.contains(upper)) {
            throw validation("Invalid field type \"" + fieldType
                    + "\". Expected one of TEXT, NUMBER, DATE, BOOLEAN, SELECT, TEXTAREA.");
        }
        return upper;
    }

    /**
     * Section normalization (round 3): blank/null → null (no explicit
     * section); otherwise trimmed, max {@value #SECTION_MAX} chars (400).
     * Callers decide null semantics: create stores the result directly,
     * patch only applies it when the request field is non-null
     * ({@code ""} therefore clears to null, {@code null} = unchanged).
     */
    private static String normalizeSection(String section) {
        String value = EmployeeMappingSupport.blankToNull(section);
        if (value == null) {
            return null;
        }
        if (value.length() > SECTION_MAX) {
            throw validation("Section must be at most " + SECTION_MAX + " characters.");
        }
        return value;
    }

    private static Integer requireSortOrder(Integer sortOrder) {
        if (sortOrder == null) {
            return 0;
        }
        if (sortOrder < 0) {
            throw validation("Sort order must be zero or greater.");
        }
        return sortOrder;
    }

    private static List<String> validateOptions(String fieldType, List<String> options) {
        boolean select = "SELECT".equals(fieldType);
        if (!select) {
            if (options != null && !options.isEmpty()) {
                throw validation("Options are only allowed for SELECT fields.");
            }
            return null;
        }
        if (options == null || options.isEmpty()) {
            throw validation("SELECT fields require at least one option.");
        }
        Set<String> seen = new LinkedHashSet<>();
        List<String> cleaned = new ArrayList<>();
        for (String option : options) {
            String value = EmployeeMappingSupport.blankToNull(option);
            if (value == null) {
                throw validation("Select options must not be blank.");
            }
            if (value.length() > OPTION_MAX) {
                throw validation("Select options must be at most " + OPTION_MAX + " characters.");
            }
            if (!seen.add(value)) {
                throw validation("Select options must be unique.");
            }
            cleaned.add(value);
        }
        return cleaned;
    }

    private void requireImmutableUnchanged(CustomFieldDef row, CustomFieldDefPatchRequest request) {
        if (request.fieldKey() != null
                && !request.fieldKey().trim().equals(row.getFieldKey())) {
            throw validation("fieldKey cannot be changed.");
        }
        if (request.fieldType() != null) {
            String supplied = EmployeeMappingSupport.blankToNull(request.fieldType());
            if (supplied == null || !supplied.toUpperCase(Locale.ROOT).equals(row.getFieldType())) {
                throw validation("fieldType cannot be changed.");
            }
        }
        if (request.entityType() != null) {
            String supplied = EmployeeMappingSupport.blankToNull(request.entityType());
            if (supplied == null || !supplied.toUpperCase(Locale.ROOT).equals(row.getEntityType())) {
                throw validation("entityType cannot be changed.");
            }
        }
    }

    // ---- lookups ----

    private void requireEmployee(String tenantId, String employeeId) {
        if (employeeId == null || employeeId.isBlank()
                || employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(employeeId, tenantId).isEmpty()) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Employee not found.");
        }
    }

    private CustomFieldDef requireDef(String tenantId, String defId) {
        if (defId == null || defId.isBlank()) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Custom field not found.");
        }
        return defRepository.findByIdAndTenantIdAndEntityTypeAndDeletedAtIsNull(defId, tenantId, ENTITY_EMPLOYEE)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404, "Custom field not found."));
    }

    /**
     * Effective active-definition limit for a tenant (round 3): plan tier via
     * {@link #PLAN_TIER_ACTIVE_DEF_LIMITS}. Null legacy port, absent
     * subscription/plan, unknown plan key, and entitlement lookup failures
     * all fall back to {@link #MAX_ACTIVE_DEFS_PER_TENANT} (an enterprise
     * tenant temporarily loses only the raised tier, never access).
     */
    int activeDefLimit(String tenantId) {
        if (entitlementPort == null) {
            return MAX_ACTIVE_DEFS_PER_TENANT;
        }
        try {
            return entitlementPort.findByTenantId(tenantId)
                    .map(TenantEntitlementPort.Entitlement::planKey)
                    .map(key -> PLAN_TIER_ACTIVE_DEF_LIMITS.getOrDefault(
                            key.trim().toLowerCase(Locale.ROOT), MAX_ACTIVE_DEFS_PER_TENANT))
                    .orElse(MAX_ACTIVE_DEFS_PER_TENANT);
        } catch (RuntimeException ex) {
            log.warn("Custom field quota: entitlement lookup failed; using default limit {}",
                    MAX_ACTIVE_DEFS_PER_TENANT);
            return MAX_ACTIVE_DEFS_PER_TENANT;
        }
    }

    /** 409 when one more active definition would exceed the tenant's tier quota. */
    private void requireActiveQuotaAvailable(String tenantId) {
        long activeCount = defRepository
                .countByTenantIdAndEntityTypeAndDeletedAtIsNullAndActiveTrue(tenantId, ENTITY_EMPLOYEE);
        int limit = activeDefLimit(tenantId);
        if (activeCount >= limit) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "Custom field limit reached: this workspace already has " + activeCount
                            + " active custom fields (max " + limit + " for this plan).");
        }
    }

    private List<CustomFieldDef> activeDefs(String tenantId) {
        return nullSafe(defRepository
                .findByTenantIdAndEntityTypeAndDeletedAtIsNullAndActiveTrueOrderBySortOrderAscFieldKeyAsc(
                        tenantId, ENTITY_EMPLOYEE));
    }

    private Map<String, CustomFieldValue> valuesByDefId(String tenantId, String employeeId) {
        Map<String, CustomFieldValue> byDefId = new LinkedHashMap<>();
        for (CustomFieldValue value : nullSafe(valueRepository
                .findByTenantIdAndEntityTypeAndEntityId(tenantId, ENTITY_EMPLOYEE, employeeId))) {
            byDefId.putIfAbsent(value.getFieldDefId(), value);
        }
        return byDefId;
    }

    // ---- mapping ----

    private List<CustomFieldValueDTO> join(List<CustomFieldDef> defs,
                                           Map<String, CustomFieldValue> byDefId,
                                           boolean hasSalaryPermission) {
        List<CustomFieldValueDTO> out = new ArrayList<>();
        for (CustomFieldDef def : defs) {
            CustomFieldValue value = def.getId() == null ? null : byDefId.get(def.getId());
            out.add(toValueDTO(def, value, hasSalaryPermission));
        }
        return out;
    }

    private CustomFieldValueDTO toValueDTO(CustomFieldDef def, CustomFieldValue row,
                                           boolean hasSalaryPermission) {
        boolean sensitive = Boolean.TRUE.equals(def.getSensitive());
        Object rawValue = typedValue(def, row);
        boolean hasValue = rawValue != null;
        // Masking first: a masked caller never triggers a decryption attempt
        // and never sees ciphertext.
        if (sensitive && hasValue && !hasSalaryPermission) {
            return valueDTO(def, sensitive, null, true, true);
        }
        // Encrypted-at-rest values (prefix-detected, so legacy plain values
        // read unchanged) decrypt here for every non-masked caller — including
        // a definition since patched to non-sensitive, whose ciphertext must
        // not leak as the value. Undecryptable values (tamper, wrong/removed
        // key) degrade to masked-style null rather than failing the read.
        if (hasValue && isTextTypedDef(def) && rawValue instanceof String stored
                && stored.startsWith(ENC_PREFIX)) {
            try {
                return valueDTO(def, sensitive, decryptText(stored), false, true);
            } catch (RuntimeException ex) {
                log.warn("Unreadable encrypted custom field value for fieldKey={} "
                        + "(decryption failed; returning masked null)", def.getFieldKey());
                return valueDTO(def, sensitive, null, true, true);
            }
        }
        return valueDTO(def, sensitive, rawValue, false, hasValue);
    }

    private static CustomFieldValueDTO valueDTO(CustomFieldDef def, boolean sensitive, Object value,
                                                boolean masked, boolean hasValue) {
        return new CustomFieldValueDTO(
                def.getId(),
                def.getFieldKey(),
                def.getLabel(),
                def.getFieldType(),
                decodeOptions(def.getOptionsJson()),
                Boolean.TRUE.equals(def.getRequired()),
                sensitive,
                value,
                masked,
                hasValue,
                def.getSection());
    }

    // ---- AES-256-GCM at rest (sensitive text-typed values only) ----

    private String encryptText(String plaintext) {
        return encryptText(plaintext, encryptionKey);
    }

    private static String encryptText(String plaintext, SecretKeySpec key) {
        try {
            byte[] nonce = new byte[GCM_NONCE_BYTES];
            SECURE_RANDOM.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, nonce));
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] combined = new byte[nonce.length + ciphertext.length];
            System.arraycopy(nonce, 0, combined, 0, nonce.length);
            System.arraycopy(ciphertext, 0, combined, nonce.length, ciphertext.length);
            return ENC_PREFIX + Base64.getEncoder().encodeToString(combined);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to encrypt sensitive custom field value.", ex);
        }
    }

    /** Current key only (the deliberate rotation path is {@link #reEncryptValues}). */
    private String decryptText(String stored) {
        if (encryptionKey == null) {
            throw new IllegalStateException("Custom field encryption key is not configured.");
        }
        return decryptText(stored, encryptionKey);
    }

    private static String decryptText(String stored, SecretKeySpec key) {
        try {
            byte[] combined = Base64.getDecoder().decode(stored.substring(ENC_PREFIX.length()));
            if (combined.length <= GCM_NONCE_BYTES) {
                throw new IllegalStateException("Encrypted custom field value is truncated.");
            }
            byte[] nonce = Arrays.copyOfRange(combined, 0, GCM_NONCE_BYTES);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, nonce));
            byte[] plaintext = cipher.doFinal(combined, GCM_NONCE_BYTES, combined.length - GCM_NONCE_BYTES);
            return new String(plaintext, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException ex) {
            // Wrapped unchecked so the read path can degrade to masked null;
            // the cause carries no value/key material.
            throw new IllegalStateException("Failed to decrypt custom field value.", ex);
        }
    }

    private static Object typedValue(CustomFieldDef def, CustomFieldValue row) {
        if (row == null || def.getFieldType() == null) {
            return null;
        }
        return switch (def.getFieldType()) {
            case "TEXT", "TEXTAREA", "SELECT" -> row.getValueText();
            case "NUMBER" -> row.getValueNumber();
            case "DATE" -> row.getValueDate() == null ? null : row.getValueDate().toString();
            case "BOOLEAN" -> row.getValueBool();
            default -> null;
        };
    }

    private static CustomFieldDefDTO toDefDTO(CustomFieldDef def) {
        return new CustomFieldDefDTO(
                def.getId(),
                def.getEntityType(),
                def.getFieldKey(),
                def.getLabel(),
                def.getFieldType(),
                decodeOptions(def.getOptionsJson()),
                Boolean.TRUE.equals(def.getRequired()),
                Boolean.TRUE.equals(def.getSensitive()),
                def.getSortOrder(),
                Boolean.TRUE.equals(def.getActive()),
                def.getSection());
    }

    // ---- SELECT options JSON codec ----

    private static String encodeOptions(List<String> options) {
        if (options == null) {
            return null;
        }
        try {
            return MAPPER.writeValueAsString(options);
        } catch (JsonProcessingException ex) {
            throw validation("Select options are invalid.");
        }
    }

    private static List<String> decodeOptions(String optionsJson) {
        if (optionsJson == null || optionsJson.isBlank()) {
            return null;
        }
        try {
            JsonNode node = MAPPER.readTree(optionsJson);
            if (node == null || !node.isArray()) {
                throw new BusinessException(ErrorCodes.INTERNAL_ERROR, 500,
                        "Stored custom field options are invalid.");
            }
            List<String> out = new ArrayList<>();
            for (JsonNode item : node) {
                if (!item.isTextual()) {
                    throw new BusinessException(ErrorCodes.INTERNAL_ERROR, 500,
                            "Stored custom field options are invalid.");
                }
                out.add(item.asText());
            }
            return List.copyOf(out);
        } catch (JsonProcessingException ex) {
            throw new BusinessException(ErrorCodes.INTERNAL_ERROR, 500,
                    "Stored custom field options are invalid.");
        }
    }

    // ---- errors ----

    private static BusinessException validation(String message) {
        return new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, message);
    }

    private static BusinessException invalidValue(String fieldKey, String detail) {
        return validation("Invalid value for custom field \"" + fieldKey + "\": " + detail);
    }

    private static <T> List<T> nullSafe(List<T> list) {
        return list == null ? List.of() : list;
    }

    /** Parsed PUT entry: either a clear or exactly one typed column set. */
    private static final class ParsedValue {
        final boolean clear;
        final String text;
        final BigDecimal number;
        final LocalDate date;
        final Boolean bool;

        private ParsedValue(boolean clear, String text, BigDecimal number, LocalDate date, Boolean bool) {
            this.clear = clear;
            this.text = text;
            this.number = number;
            this.date = date;
            this.bool = bool;
        }

        static ParsedValue clearing() {
            return new ParsedValue(true, null, null, null, null);
        }

        static ParsedValue ofText(String value) {
            return new ParsedValue(false, value, null, null, null);
        }

        static ParsedValue ofNumber(BigDecimal value) {
            return new ParsedValue(false, null, value, null, null);
        }

        static ParsedValue ofDate(LocalDate value) {
            return new ParsedValue(false, null, null, value, null);
        }

        static ParsedValue ofBool(Boolean value) {
            return new ParsedValue(false, null, null, null, value);
        }
    }
}
