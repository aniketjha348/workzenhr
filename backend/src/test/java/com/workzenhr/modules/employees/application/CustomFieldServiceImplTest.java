package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.employees.domain.CustomFieldDef;
import com.workzenhr.modules.employees.domain.CustomFieldValue;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.infrastructure.CustomFieldDefRepository;
import com.workzenhr.modules.employees.infrastructure.CustomFieldValueRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import com.workzenhr.platform.tenant.TenantEntitlementPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit tests (Mockito, no Spring/DB) for {@link CustomFieldServiceImpl} (V24). */
class CustomFieldServiceImplTest {

    private EmployeeRepository employeeRepository;
    private CustomFieldDefRepository defRepository;
    private CustomFieldValueRepository valueRepository;
    private CustomFieldServiceImpl service;

    private static final EmployeeActorContext CTX = new EmployeeActorContext(
            "tenant-1", "hr@example.com", "HR_ADMIN", "user-1", null, List.of());
    private static final EmployeeActorContext SALARY_CTX = new EmployeeActorContext(
            "tenant-1", "hr@example.com", "HR_ADMIN", "user-1", null,
            List.of("employees:read_salary"));

    // Fixed deterministic test keys (32 bytes each, Base64) — never production keys.
    private static final String KEY_A = Base64.getEncoder().encodeToString(new byte[32]);
    private static final String KEY_B = keyOf((byte) 0x01);

    private static String keyOf(byte fill) {
        byte[] bytes = new byte[32];
        Arrays.fill(bytes, fill);
        return Base64.getEncoder().encodeToString(bytes);
    }

    @BeforeEach
    void setUp() {
        employeeRepository = mock(EmployeeRepository.class);
        defRepository = mock(CustomFieldDefRepository.class);
        valueRepository = mock(CustomFieldValueRepository.class);
        service = new CustomFieldServiceImpl(employeeRepository, defRepository, valueRepository);

        Employee employee = new Employee();
        employee.setId("emp-1");
        employee.setTenantId("tenant-1");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(employee));
        when(defRepository.save(any(CustomFieldDef.class))).thenAnswer(invocation -> {
            CustomFieldDef d = invocation.getArgument(0);
            if (d.getId() == null) d.setId("def-new");
            return d;
        });
        when(valueRepository.save(any(CustomFieldValue.class))).thenAnswer(invocation -> {
            CustomFieldValue v = invocation.getArgument(0);
            if (v.getId() == null) v.setId("val-new");
            return v;
        });
    }

    // ---- helpers ----

    private static CustomFieldDef def(String id, String key, String type, String optionsJson,
                                      boolean required, boolean sensitive) {
        CustomFieldDef d = new CustomFieldDef();
        d.setId(id);
        d.setTenantId("tenant-1");
        d.setEntityType("EMPLOYEE");
        d.setFieldKey(key);
        d.setLabel(key);
        d.setFieldType(type);
        d.setOptionsJson(optionsJson);
        d.setRequired(required);
        d.setSensitive(sensitive);
        d.setSortOrder(0);
        d.setActive(Boolean.TRUE);
        return d;
    }

    private static CustomFieldValue value(String id, String defId, String text, BigDecimal number,
                                          LocalDate date, Boolean bool) {
        CustomFieldValue v = new CustomFieldValue();
        v.setId(id);
        v.setTenantId("tenant-1");
        v.setEntityType("EMPLOYEE");
        v.setEntityId("emp-1");
        v.setFieldDefId(defId);
        v.setValueText(text);
        v.setValueNumber(number);
        v.setValueDate(date);
        v.setValueBool(bool);
        return v;
    }

    private void stubActiveDefs(CustomFieldDef... defs) {
        when(defRepository.findByTenantIdAndEntityTypeAndDeletedAtIsNullAndActiveTrueOrderBySortOrderAscFieldKeyAsc(
                eq("tenant-1"), eq("EMPLOYEE"))).thenReturn(List.of(defs));
    }

    /** Service over the same mock repos with plan entitlement stubbed (null planKey = no subscription). */
    private CustomFieldServiceImpl newServiceWithPlan(String planKey) {
        TenantEntitlementPort entitlement = mock(TenantEntitlementPort.class);
        when(entitlement.findByTenantId(eq("tenant-1"))).thenReturn(planKey == null
                ? Optional.empty()
                : Optional.of(new TenantEntitlementPort.Entitlement(
                        "sub-1", "plan-1", planKey, planKey, "ACTIVE", "MONTHLY", 10,
                        null, null, null, null)));
        return new CustomFieldServiceImpl(
                employeeRepository, defRepository, valueRepository, entitlement);
    }

    /** Service over the same mock repos with a key injected via the setter path. */
    private CustomFieldServiceImpl newServiceWithKey(String base64Key) {
        CustomFieldServiceImpl encrypted = new CustomFieldServiceImpl(
                employeeRepository, defRepository, valueRepository);
        encrypted.setEncryptionKeyBase64(base64Key);
        return encrypted;
    }

    private void stubActiveCount(long count) {
        when(defRepository.countByTenantIdAndEntityTypeAndDeletedAtIsNullAndActiveTrue(
                eq("tenant-1"), eq("EMPLOYEE"))).thenReturn(count);
    }

    private void stubExistingValues(CustomFieldValue... values) {
        when(valueRepository.findByTenantIdAndEntityTypeAndEntityId(
                eq("tenant-1"), eq("EMPLOYEE"), eq("emp-1"))).thenReturn(List.of(values));
    }

    private static CustomFieldValuesRequest putRequest(Object... keyValues) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            values.put((String) keyValues[i], keyValues[i + 1]);
        }
        return new CustomFieldValuesRequest(values);
    }

    private static CustomFieldValueDTO byKey(List<CustomFieldValueDTO> list, String key) {
        return list.stream().filter(d -> d.fieldKey().equals(key)).findFirst().orElseThrow();
    }

    // ---- definitions ----

    @Test
    void createDefUsesTenantFromContextAndDefaults() {
        CustomFieldDefDTO dto = service.createDef(CTX, new CustomFieldDefCreateRequest(
                "blood_group", "Blood Group", "TEXT", null, null, null, null, null, null));

        ArgumentCaptor<CustomFieldDef> captor = ArgumentCaptor.forClass(CustomFieldDef.class);
        verify(defRepository).save(captor.capture());
        assertEquals("tenant-1", captor.getValue().getTenantId());
        assertEquals("EMPLOYEE", captor.getValue().getEntityType());
        assertEquals("def-new", dto.id());
        assertEquals("blood_group", dto.fieldKey());
        assertFalse(dto.required());
        assertFalse(dto.sensitive());
        assertTrue(dto.active());
        assertEquals(0, dto.sortOrder());
        assertNull(dto.options());
    }

    @Test
    void createSelectDefStoresOptionsJson() {
        CustomFieldDefDTO dto = service.createDef(CTX, new CustomFieldDefCreateRequest(
                "grade_band", "Grade Band", "SELECT", List.of("A", "B"),
                Boolean.TRUE, Boolean.FALSE, 2, null, "EMPLOYEE"));

        ArgumentCaptor<CustomFieldDef> captor = ArgumentCaptor.forClass(CustomFieldDef.class);
        verify(defRepository).save(captor.capture());
        assertEquals("[\"A\",\"B\"]", captor.getValue().getOptionsJson());
        assertEquals(List.of("A", "B"), dto.options());
        assertEquals(2, dto.sortOrder());
    }

    @Test
    void createDefDuplicateFieldKeyConflicts409() {
        when(defRepository.existsByTenantIdAndEntityTypeAndFieldKeyAndDeletedAtIsNull(
                eq("tenant-1"), eq("EMPLOYEE"), eq("blood_group"))).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.createDef(CTX,
                new CustomFieldDefCreateRequest("blood_group", "Blood Group", "TEXT",
                        null, null, null, null, null, null)));
        assertEquals(ErrorCodes.CONFLICT, ex.errorCode());
        assertEquals(409, ex.status());
        verify(defRepository, never()).save(any());
    }

    @Test
    void createDefRejectsInvalidKeyTypeAndOptions() {
        BusinessException badKey = assertThrows(BusinessException.class, () -> service.createDef(CTX,
                new CustomFieldDefCreateRequest("Blood-Group", "Blood", "TEXT",
                        null, null, null, null, null, null)));
        assertEquals(400, badKey.status());
        assertEquals(ErrorCodes.VALIDATION_FAILED, badKey.errorCode());

        BusinessException badType = assertThrows(BusinessException.class, () -> service.createDef(CTX,
                new CustomFieldDefCreateRequest("blood_group", "Blood", "WIDGET",
                        null, null, null, null, null, null)));
        assertTrue(badType.getMessage().contains("field type"), badType.getMessage());

        BusinessException selectNoOptions = assertThrows(BusinessException.class, () -> service.createDef(CTX,
                new CustomFieldDefCreateRequest("grade_band", "Grade", "SELECT",
                        null, null, null, null, null, null)));
        assertTrue(selectNoOptions.getMessage().contains("at least one option"), selectNoOptions.getMessage());

        BusinessException textWithOptions = assertThrows(BusinessException.class, () -> service.createDef(CTX,
                new CustomFieldDefCreateRequest("blood_group", "Blood", "TEXT",
                        List.of("A"), null, null, null, null, null)));
        assertTrue(textWithOptions.getMessage().contains("only allowed for SELECT"), textWithOptions.getMessage());

        BusinessException wrongEntity = assertThrows(BusinessException.class, () -> service.createDef(CTX,
                new CustomFieldDefCreateRequest("blood_group", "Blood", "TEXT",
                        null, null, null, null, null, "DEPARTMENT")));
        assertTrue(wrongEntity.getMessage().contains("Only EMPLOYEE"), wrongEntity.getMessage());

        verify(defRepository, never()).save(any());
    }

    @Test
    void patchDefRejectsFieldTypeChangeAndSoftDeleteWorks() {
        CustomFieldDef row = def("def-1", "blood_group", "TEXT", null, false, false);
        when(defRepository.findByIdAndTenantIdAndEntityTypeAndDeletedAtIsNull(
                eq("def-1"), eq("tenant-1"), eq("EMPLOYEE"))).thenReturn(Optional.of(row));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.patchDef(CTX, "def-1",
                new CustomFieldDefPatchRequest(null, null, "NUMBER", null, null, null, null, null, null)));
        assertTrue(ex.getMessage().contains("cannot be changed"), ex.getMessage());

        service.deleteDef(CTX, "def-1");
        assertNotNull(row.getDeletedAt());
        assertEquals(Boolean.FALSE, row.getActive());
        verify(defRepository).save(row);
    }

    @Test
    void listDefsIsTenantScopedFromContext() {
        when(defRepository.findByTenantIdAndEntityTypeAndDeletedAtIsNullOrderBySortOrderAscFieldKeyAsc(
                eq("tenant-1"), eq("EMPLOYEE")))
                .thenReturn(List.of(def("def-1", "blood_group", "TEXT", null, false, false)));

        List<CustomFieldDefDTO> out = service.listDefs(CTX);

        assertEquals(1, out.size());
        assertEquals("blood_group", out.get(0).fieldKey());
        verify(defRepository).findByTenantIdAndEntityTypeAndDeletedAtIsNullOrderBySortOrderAscFieldKeyAsc(
                eq("tenant-1"), eq("EMPLOYEE"));
    }

    // ---- values: type matrix ----

    @Test
    void putValuesParsesAllFieldTypes() {
        stubActiveDefs(
                def("def-txt", "nickname", "TEXT", null, false, false),
                def("def-num", "score", "NUMBER", null, false, false),
                def("def-date", "anniversary", "DATE", null, false, false),
                def("def-bool", "remote_ok", "BOOLEAN", null, false, false),
                def("def-sel", "grade_band", "SELECT", "[\"A\",\"B\"]", false, false),
                def("def-area", "notes", "TEXTAREA", null, false, false));
        stubExistingValues();

        List<CustomFieldValueDTO> out = service.putValues(CTX, "emp-1", putRequest(
                "nickname", "  hi  ",
                "score", "42.5",
                "anniversary", "2026-02-28",
                "remote_ok", "true",
                "grade_band", "A",
                "notes", "  some long notes  "));

        ArgumentCaptor<CustomFieldValue> captor = ArgumentCaptor.forClass(CustomFieldValue.class);
        verify(valueRepository, times(6)).save(captor.capture());
        Map<String, CustomFieldValue> saved = new LinkedHashMap<>();
        for (CustomFieldValue v : captor.getAllValues()) {
            saved.put(v.getFieldDefId(), v);
            assertEquals("tenant-1", v.getTenantId());
            assertEquals("emp-1", v.getEntityId());
        }
        assertEquals("hi", saved.get("def-txt").getValueText());
        assertEquals(0, saved.get("def-num").getValueNumber().compareTo(new BigDecimal("42.5000")));
        assertEquals(LocalDate.of(2026, 2, 28), saved.get("def-date").getValueDate());
        assertEquals(Boolean.TRUE, saved.get("def-bool").getValueBool());
        assertEquals("A", saved.get("def-sel").getValueText());
        assertEquals("some long notes", saved.get("def-area").getValueText());

        assertEquals("hi", byKey(out, "nickname").value());
        assertEquals("2026-02-28", byKey(out, "anniversary").value());
        assertEquals(Boolean.TRUE, byKey(out, "remote_ok").value());
        assertTrue(byKey(out, "score").hasValue());
    }

    @Test
    void putValuesRejectsInvalidNumberDateAndBoolean() {
        stubActiveDefs(
                def("def-num", "score", "NUMBER", null, false, false),
                def("def-date", "anniversary", "DATE", null, false, false),
                def("def-bool", "remote_ok", "BOOLEAN", null, false, false));
        stubExistingValues();

        BusinessException badNumber = assertThrows(BusinessException.class,
                () -> service.putValues(CTX, "emp-1", putRequest("score", "abc")));
        assertEquals(400, badNumber.status());
        assertTrue(badNumber.getMessage().contains("must be a number"), badNumber.getMessage());

        BusinessException badDate = assertThrows(BusinessException.class,
                () -> service.putValues(CTX, "emp-1", putRequest("anniversary", "2026-02-30")));
        assertTrue(badDate.getMessage().contains("real calendar date"), badDate.getMessage());

        BusinessException badBool = assertThrows(BusinessException.class,
                () -> service.putValues(CTX, "emp-1", putRequest("remote_ok", "yes")));
        assertTrue(badBool.getMessage().contains("true or false"), badBool.getMessage());

        verify(valueRepository, never()).save(any());
    }

    @Test
    void putValuesRejectsSelectOutOfOptionsUnknownKeyAndLongText() {
        stubActiveDefs(
                def("def-sel", "grade_band", "SELECT", "[\"A\",\"B\"]", false, false),
                def("def-txt", "nickname", "TEXT", null, false, false));
        stubExistingValues();

        BusinessException outOfOptions = assertThrows(BusinessException.class,
                () -> service.putValues(CTX, "emp-1", putRequest("grade_band", "Z")));
        assertTrue(outOfOptions.getMessage().contains("not one of the allowed options"),
                outOfOptions.getMessage());

        BusinessException unknown = assertThrows(BusinessException.class,
                () -> service.putValues(CTX, "emp-1", putRequest("nope", "x")));
        assertTrue(unknown.getMessage().contains("Unknown custom field"), unknown.getMessage());

        BusinessException tooLong = assertThrows(BusinessException.class,
                () -> service.putValues(CTX, "emp-1", putRequest("nickname", "x".repeat(256))));
        assertTrue(tooLong.getMessage().contains("exceeds 255"), tooLong.getMessage());

        verify(valueRepository, never()).save(any());
    }

    // ---- values: required semantics + clearing ----

    @Test
    void requiredOnFirstSaveMissingRejectedAndNothingPersisted() {
        stubActiveDefs(
                def("def-req", "passport_number", "TEXT", null, true, false),
                def("def-opt", "nickname", "TEXT", null, false, false));
        stubExistingValues();

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.putValues(CTX, "emp-1", putRequest("nickname", "hi")));
        assertTrue(ex.getMessage().contains("Missing required custom field"), ex.getMessage());
        verify(valueRepository, never()).save(any());
    }

    @Test
    void requiredOnFirstSaveSatisfiedSaves() {
        stubActiveDefs(
                def("def-req", "passport_number", "TEXT", null, true, false),
                def("def-opt", "nickname", "TEXT", null, false, false));
        stubExistingValues();

        List<CustomFieldValueDTO> out = service.putValues(CTX, "emp-1",
                putRequest("passport_number", "P123", "nickname", "hi"));

        assertEquals("P123", byKey(out, "passport_number").value());
        verify(valueRepository, times(2)).save(any(CustomFieldValue.class));
    }

    @Test
    void subsequentPartialPutDoesNotRevalidateRequired() {
        stubActiveDefs(
                def("def-req", "passport_number", "TEXT", null, true, false),
                def("def-opt", "nickname", "TEXT", null, false, false));
        // Employee already has a value (grandfathered incomplete record).
        stubExistingValues(value("val-1", "def-opt", "old", null, null, null));

        List<CustomFieldValueDTO> out = service.putValues(CTX, "emp-1",
                putRequest("nickname", "new"));

        assertEquals("new", byKey(out, "nickname").value());
        assertFalse(byKey(out, "passport_number").hasValue());
    }

    @Test
    void clearingRequiredRejectedButClearingOptionalDeletesRow() {
        stubActiveDefs(
                def("def-req", "passport_number", "TEXT", null, true, false),
                def("def-opt", "nickname", "TEXT", null, false, false));
        CustomFieldValue reqRow = value("val-req", "def-req", "P123", null, null, null);
        CustomFieldValue optRow = value("val-opt", "def-opt", "hi", null, null, null);
        stubExistingValues(reqRow, optRow);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.putValues(CTX, "emp-1", putRequest("passport_number", null)));
        assertTrue(ex.getMessage().contains("cannot be cleared"), ex.getMessage());

        List<CustomFieldValueDTO> out = service.putValues(CTX, "emp-1",
                putRequest("nickname", null));
        verify(valueRepository).delete(optRow);
        assertFalse(byKey(out, "nickname").hasValue());
        assertNull(byKey(out, "nickname").value());
    }

    // ---- values: sensitive masking + tenant scoping ----

    @Test
    void sensitiveValueMaskedWithoutSalaryPermissionOnly() {
        stubActiveDefs(def("def-sec", "pan_card", "TEXT", null, false, true));
        stubExistingValues(value("val-sec", "def-sec", "ABCDE1234F", null, null, null));

        CustomFieldValueDTO masked = byKey(service.listValues(CTX, "emp-1"), "pan_card");
        assertTrue(masked.sensitive());
        assertTrue(masked.masked());
        assertTrue(masked.hasValue());
        assertNull(masked.value());

        CustomFieldValueDTO visible = byKey(service.listValues(SALARY_CTX, "emp-1"), "pan_card");
        assertFalse(visible.masked());
        assertEquals("ABCDE1234F", visible.value());
    }

    @Test
    void putResponseMasksSensitiveValueWithoutSalaryPermission() {
        stubActiveDefs(def("def-sec", "pan_card", "TEXT", null, false, true));
        stubExistingValues();

        List<CustomFieldValueDTO> out = service.putValues(CTX, "emp-1",
                putRequest("pan_card", "ABCDE1234F"));

        CustomFieldValueDTO dto = byKey(out, "pan_card");
        assertTrue(dto.masked());
        assertNull(dto.value());
        assertTrue(dto.hasValue());

        ArgumentCaptor<CustomFieldValue> captor = ArgumentCaptor.forClass(CustomFieldValue.class);
        verify(valueRepository).save(captor.capture());
        assertEquals("ABCDE1234F", captor.getValue().getValueText());
    }

    @Test
    void foreignEmployeeReadsAs404() {
        BusinessException listEx = assertThrows(BusinessException.class,
                () -> service.listValues(CTX, "emp-ghost"));
        assertEquals(ErrorCodes.NOT_FOUND, listEx.errorCode());
        assertEquals(404, listEx.status());
        assertEquals("Employee not found.", listEx.getMessage());

        BusinessException putEx = assertThrows(BusinessException.class,
                () -> service.putValues(CTX, "emp-ghost", putRequest("nickname", "hi")));
        assertEquals(404, putEx.status());
        verify(valueRepository, never()).save(any());
    }

    // ---- encryption at rest (round 2) ----

    @Test
    void sensitiveTextValuesEncryptedAtRestAndRoundTripForSalaryCaller() {
        CustomFieldServiceImpl encrypted = newServiceWithKey(KEY_A);
        assertTrue(encrypted.encryptionEnabled());
        stubActiveDefs(
                def("def-sec", "pan_card", "TEXT", null, false, true),
                def("def-area", "notes", "TEXTAREA", null, false, true),
                def("def-sel", "grade_band", "SELECT", "[\"A\",\"B\"]", false, true),
                def("def-plain", "nickname", "TEXT", null, false, false));
        stubExistingValues();

        List<CustomFieldValueDTO> echo = encrypted.putValues(SALARY_CTX, "emp-1", putRequest(
                "pan_card", "ABCDE1234F",
                "notes", "sensitive notes",
                "grade_band", "A",
                "nickname", "hi"));

        ArgumentCaptor<CustomFieldValue> captor = ArgumentCaptor.forClass(CustomFieldValue.class);
        verify(valueRepository, times(4)).save(captor.capture());
        Map<String, CustomFieldValue> saved = new LinkedHashMap<>();
        for (CustomFieldValue v : captor.getAllValues()) {
            saved.put(v.getFieldDefId(), v);
        }
        assertTrue(saved.get("def-sec").getValueText().startsWith("enc:v1:"),
                saved.get("def-sec").getValueText());
        assertFalse(saved.get("def-sec").getValueText().contains("ABCDE1234F"));
        assertTrue(saved.get("def-area").getValueText().startsWith("enc:v1:"));
        assertFalse(saved.get("def-area").getValueText().contains("sensitive notes"));
        assertTrue(saved.get("def-sel").getValueText().startsWith("enc:v1:"));
        // Non-sensitive text stays plain even with a key configured.
        assertEquals("hi", saved.get("def-plain").getValueText());

        // PUT echo decrypts for the salary-permitted caller.
        assertEquals("ABCDE1234F", byKey(echo, "pan_card").value());
        assertEquals("sensitive notes", byKey(echo, "notes").value());
        assertEquals("A", byKey(echo, "grade_band").value());

        // Stored rows round-trip through a fresh read; masked callers see
        // masked null (never ciphertext).
        stubExistingValues(saved.get("def-sec"), saved.get("def-area"),
                saved.get("def-sel"), saved.get("def-plain"));
        assertEquals("ABCDE1234F", byKey(encrypted.listValues(SALARY_CTX, "emp-1"), "pan_card").value());
        CustomFieldValueDTO masked = byKey(encrypted.listValues(CTX, "emp-1"), "pan_card");
        assertTrue(masked.masked());
        assertTrue(masked.hasValue());
        assertNull(masked.value());
        assertEquals("hi", byKey(encrypted.listValues(CTX, "emp-1"), "nickname").value());

        // Fresh nonce per write: re-putting the same plaintext re-encrypts.
        String firstCiphertext = saved.get("def-sec").getValueText();
        encrypted.putValues(SALARY_CTX, "emp-1", putRequest("pan_card", "ABCDE1234F"));
        assertFalse(firstCiphertext.equals(saved.get("def-sec").getValueText()));
    }

    @Test
    void legacyPlainSensitiveValueStillReadsWithKeyEnabled() {
        CustomFieldServiceImpl encrypted = newServiceWithKey(KEY_A);
        stubActiveDefs(def("def-sec", "pan_card", "TEXT", null, false, true));
        // Pre-encryption-era row: plain value, no enc:v1: prefix.
        stubExistingValues(value("val-sec", "def-sec", "ABCDE1234F", null, null, null));

        CustomFieldValueDTO visible = byKey(encrypted.listValues(SALARY_CTX, "emp-1"), "pan_card");
        assertFalse(visible.masked());
        assertEquals("ABCDE1234F", visible.value());

        CustomFieldValueDTO masked = byKey(encrypted.listValues(CTX, "emp-1"), "pan_card");
        assertTrue(masked.masked());
        assertNull(masked.value());
        assertTrue(masked.hasValue());
    }

    @Test
    void tamperedOrWrongKeyCiphertextDegradesToMaskedNull() {
        CustomFieldServiceImpl encryptedA = newServiceWithKey(KEY_A);
        stubActiveDefs(def("def-sec", "pan_card", "TEXT", null, false, true));
        stubExistingValues();
        encryptedA.putValues(SALARY_CTX, "emp-1", putRequest("pan_card", "ABCDE1234F"));

        ArgumentCaptor<CustomFieldValue> captor = ArgumentCaptor.forClass(CustomFieldValue.class);
        verify(valueRepository).save(captor.capture());
        String stored = captor.getValue().getValueText();
        assertTrue(stored.startsWith("enc:v1:"));

        // Tamper: flip one payload character (breaks the GCM tag).
        int flipAt = "enc:v1:".length() + 2;
        char flipped = stored.charAt(flipAt) == 'A' ? 'B' : 'A';
        String tampered = stored.substring(0, flipAt) + flipped + stored.substring(flipAt + 1);
        stubExistingValues(value("val-sec", "def-sec", tampered, null, null, null));
        CustomFieldValueDTO tamperedRead = byKey(encryptedA.listValues(SALARY_CTX, "emp-1"), "pan_card");
        assertNull(tamperedRead.value());
        assertTrue(tamperedRead.hasValue());
        assertTrue(tamperedRead.masked(), "undecryptable authorized read is masked-style null");

        // Wrong key: ciphertext written under KEY_A read by a KEY_B service.
        CustomFieldServiceImpl encryptedB = newServiceWithKey(KEY_B);
        stubExistingValues(value("val-sec", "def-sec", stored, null, null, null));
        CustomFieldValueDTO wrongKeyRead = byKey(encryptedB.listValues(SALARY_CTX, "emp-1"), "pan_card");
        assertNull(wrongKeyRead.value());
        assertTrue(wrongKeyRead.hasValue());
        assertTrue(wrongKeyRead.masked());

        // No key at all: encrypted rows are likewise unreadable (masked null),
        // while the same service still reads legacy plain rows (covered above).
        stubExistingValues(value("val-sec", "def-sec", stored, null, null, null));
        CustomFieldValueDTO noKeyRead = byKey(service.listValues(SALARY_CTX, "emp-1"), "pan_card");
        assertNull(noKeyRead.value());
        assertTrue(noKeyRead.masked());
    }

    @Test
    void sensitiveNumberStaysPlainWithKeyConfiguredDocumentedLimitation() {
        CustomFieldServiceImpl encrypted = newServiceWithKey(KEY_A);
        stubActiveDefs(def("def-num", "score", "NUMBER", null, false, true));
        stubExistingValues();

        encrypted.putValues(SALARY_CTX, "emp-1", putRequest("score", "42.5"));

        ArgumentCaptor<CustomFieldValue> captor = ArgumentCaptor.forClass(CustomFieldValue.class);
        verify(valueRepository).save(captor.capture());
        // Typed columns cannot hold ciphertext: NUMBER stores plain even when
        // sensitive + key configured. Masking still applies on read.
        assertNull(captor.getValue().getValueText());
        assertEquals(0, captor.getValue().getValueNumber().compareTo(new BigDecimal("42.5000")));

        stubExistingValues(captor.getValue());
        assertTrue(byKey(encrypted.listValues(SALARY_CTX, "emp-1"), "score").hasValue());
        CustomFieldValueDTO masked = byKey(encrypted.listValues(CTX, "emp-1"), "score");
        assertTrue(masked.masked());
        assertNull(masked.value());
    }

    @Test
    void invalidEncryptionKeyRejectedAndBlankDisables() {
        IllegalStateException badBase64 = assertThrows(IllegalStateException.class,
                () -> newServiceWithKey("not-base64!!"));
        assertTrue(badBase64.getMessage().contains("encryption-key"), badBase64.getMessage());

        String sixteenBytes = Base64.getEncoder().encodeToString(new byte[16]);
        IllegalStateException wrongLength = assertThrows(IllegalStateException.class,
                () -> newServiceWithKey(sixteenBytes));
        assertTrue(wrongLength.getMessage().contains("32 bytes"), wrongLength.getMessage());

        CustomFieldServiceImpl disabled = newServiceWithKey("");
        assertFalse(disabled.encryptionEnabled());
        stubActiveDefs(def("def-sec", "pan_card", "TEXT", null, false, true));
        stubExistingValues();
        disabled.putValues(SALARY_CTX, "emp-1", putRequest("pan_card", "ABCDE1234F"));
        ArgumentCaptor<CustomFieldValue> captor = ArgumentCaptor.forClass(CustomFieldValue.class);
        verify(valueRepository).save(captor.capture());
        assertEquals("ABCDE1234F", captor.getValue().getValueText());
    }

    // ---- active-def quota (round 2) ----

    @Test
    void createActiveDefAtQuotaBoundary() {
        int max = CustomFieldServiceImpl.MAX_ACTIVE_DEFS_PER_TENANT;

        stubActiveCount(max - 1);
        CustomFieldDefDTO created = service.createDef(CTX, new CustomFieldDefCreateRequest(
                "field_new", "New", "TEXT", null, null, null, null, null, null));
        assertTrue(created.active());

        stubActiveCount(max);
        BusinessException ex = assertThrows(BusinessException.class, () -> service.createDef(CTX,
                new CustomFieldDefCreateRequest("field_over", "Over", "TEXT",
                        null, null, null, null, null, null)));
        assertEquals(ErrorCodes.CONFLICT, ex.errorCode());
        assertEquals(409, ex.status());
        assertTrue(ex.getMessage().contains(String.valueOf(max)), ex.getMessage());
        verify(defRepository, times(1)).save(any(CustomFieldDef.class));
    }

    @Test
    void createInactiveDefAtQuotaIsAllowed() {
        stubActiveCount(CustomFieldServiceImpl.MAX_ACTIVE_DEFS_PER_TENANT);

        CustomFieldDefDTO created = service.createDef(CTX, new CustomFieldDefCreateRequest(
                "field_inactive", "Inactive", "TEXT", null, null, null, null, Boolean.FALSE, null));

        assertFalse(created.active());
        verify(defRepository).save(any(CustomFieldDef.class));
    }

    @Test
    void patchReactivatingAtQuotaConflictsAndLeavesRowInactive() {
        CustomFieldDef row = def("def-1", "blood_group", "TEXT", null, false, false);
        row.setActive(Boolean.FALSE);
        when(defRepository.findByIdAndTenantIdAndEntityTypeAndDeletedAtIsNull(
                eq("def-1"), eq("tenant-1"), eq("EMPLOYEE"))).thenReturn(Optional.of(row));
        stubActiveCount(CustomFieldServiceImpl.MAX_ACTIVE_DEFS_PER_TENANT);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.patchDef(CTX, "def-1",
                new CustomFieldDefPatchRequest(null, null, null, null, null, null, null, Boolean.TRUE, null)));

        assertEquals(ErrorCodes.CONFLICT, ex.errorCode());
        assertEquals(409, ex.status());
        assertTrue(ex.getMessage().contains(String.valueOf(CustomFieldServiceImpl.MAX_ACTIVE_DEFS_PER_TENANT)),
                ex.getMessage());
        assertEquals(Boolean.FALSE, row.getActive());
        verify(defRepository, never()).save(any());
    }

    @Test
    void patchReactivatingBelowQuotaSucceeds() {
        CustomFieldDef row = def("def-1", "blood_group", "TEXT", null, false, false);
        row.setActive(Boolean.FALSE);
        when(defRepository.findByIdAndTenantIdAndEntityTypeAndDeletedAtIsNull(
                eq("def-1"), eq("tenant-1"), eq("EMPLOYEE"))).thenReturn(Optional.of(row));
        stubActiveCount(CustomFieldServiceImpl.MAX_ACTIVE_DEFS_PER_TENANT - 1);

        CustomFieldDefDTO dto = service.patchDef(CTX, "def-1",
                new CustomFieldDefPatchRequest(null, null, null, null, null, null, null, Boolean.TRUE, null));

        assertTrue(dto.active());
        verify(defRepository).save(row);
    }

    @Test
    void patchActiveTrueOnAlreadyActiveDefAtQuotaSucceeds() {
        CustomFieldDef row = def("def-1", "blood_group", "TEXT", null, false, false);
        row.setActive(Boolean.TRUE);
        when(defRepository.findByIdAndTenantIdAndEntityTypeAndDeletedAtIsNull(
                eq("def-1"), eq("tenant-1"), eq("EMPLOYEE"))).thenReturn(Optional.of(row));
        stubActiveCount(CustomFieldServiceImpl.MAX_ACTIVE_DEFS_PER_TENANT);

        // Already counted in the quota: re-asserting active=true must not
        // double-count, so the patch (label change) goes through.
        CustomFieldDefDTO dto = service.patchDef(CTX, "def-1",
                new CustomFieldDefPatchRequest(null, "Blood Group 2", null, null, null, null, null, Boolean.TRUE, null));

        assertTrue(dto.active());
        assertEquals("Blood Group 2", dto.label());
        verify(defRepository).save(row);
    }

    // ---- section grouping (round 3, V33) ----

    @Test
    void createDefSectionTrimmedBlankBecomesNullAndExposedOnDtoAndValueDto() {
        CustomFieldDefDTO dto = service.createDef(CTX, new CustomFieldDefCreateRequest(
                "blood_group", "Blood Group", "TEXT", null, null, null, null, null, null,
                "  Identity  "));
        assertEquals("Identity", dto.section());

        CustomFieldDefDTO blank = service.createDef(CTX, new CustomFieldDefCreateRequest(
                "nickname", "Nickname", "TEXT", null, null, null, null, null, null, "   "));
        assertNull(blank.section());

        // Value DTO carries the same additive section (detail embedding uses it too).
        CustomFieldDef grouped = def("def-sec", "pan_card", "TEXT", null, false, false);
        grouped.setSection("Identity");
        stubActiveDefs(grouped);
        stubExistingValues();
        assertEquals("Identity", byKey(service.listValues(CTX, "emp-1"), "pan_card").section());
    }

    @Test
    void createDefSectionTooLongRejected() {
        BusinessException ex = assertThrows(BusinessException.class, () -> service.createDef(CTX,
                new CustomFieldDefCreateRequest("blood_group", "Blood", "TEXT",
                        null, null, null, null, null, null, "x".repeat(256))));
        assertEquals(400, ex.status());
        assertTrue(ex.getMessage().contains("Section must be at most 255"), ex.getMessage());
        verify(defRepository, never()).save(any());
    }

    @Test
    void patchSectionNullUnchangedBlankClearsValueSets() {
        CustomFieldDef row = def("def-1", "blood_group", "TEXT", null, false, false);
        row.setSection("Identity");
        when(defRepository.findByIdAndTenantIdAndEntityTypeAndDeletedAtIsNull(
                eq("def-1"), eq("tenant-1"), eq("EMPLOYEE"))).thenReturn(Optional.of(row));

        // null = unchanged (existing patch convention).
        CustomFieldDefDTO unchanged = service.patchDef(CTX, "def-1",
                new CustomFieldDefPatchRequest(null, null, null, null, null, null, null, null, null, null));
        assertEquals("Identity", unchanged.section());
        assertEquals("Identity", row.getSection());

        // Explicit "" = clear to null (default section).
        CustomFieldDefDTO cleared = service.patchDef(CTX, "def-1",
                new CustomFieldDefPatchRequest(null, null, null, null, null, null, null, null, null, ""));
        assertNull(cleared.section());
        assertNull(row.getSection());

        // Non-blank value is trimmed and stored.
        CustomFieldDefDTO set = service.patchDef(CTX, "def-1",
                new CustomFieldDefPatchRequest(null, null, null, null, null, null, null, null, null, "  Bank "));
        assertEquals("Bank", set.section());

        // Over-long section rejected before mutation (label also untouched).
        BusinessException ex = assertThrows(BusinessException.class, () -> service.patchDef(CTX, "def-1",
                new CustomFieldDefPatchRequest(null, "New Label", null, null, null, null, null, null, null,
                        "x".repeat(256))));
        assertEquals(400, ex.status());
        assertEquals("blood_group", row.getLabel());
        assertEquals("Bank", row.getSection());
    }

    // ---- plan-tier quota (round 3) ----

    @Test
    void quotaTiersResolveFromPlanKeyWithDefaultFallback() {
        assertEquals(500, newServiceWithPlan("enterprise").activeDefLimit("tenant-1"));
        assertEquals(500, newServiceWithPlan(" Enterprise ").activeDefLimit("tenant-1"));
        assertEquals(100, newServiceWithPlan("starter").activeDefLimit("tenant-1"));
        assertEquals(100, newServiceWithPlan("professional").activeDefLimit("tenant-1"));
        assertEquals(100, newServiceWithPlan("business").activeDefLimit("tenant-1"));
        assertEquals(100, newServiceWithPlan("acme-custom").activeDefLimit("tenant-1"));
        assertEquals(100, newServiceWithPlan(null).activeDefLimit("tenant-1"));
        // Legacy construction (null port) = default tier.
        assertEquals(100, service.activeDefLimit("tenant-1"));
    }

    @Test
    void enterpriseQuotaAllowsBeyondDefaultAndBlocksAt500() {
        CustomFieldServiceImpl enterprise = newServiceWithPlan("enterprise");

        stubActiveCount(CustomFieldServiceImpl.MAX_ACTIVE_DEFS_PER_TENANT);
        CustomFieldDefDTO created = enterprise.createDef(CTX, new CustomFieldDefCreateRequest(
                "field_new", "New", "TEXT", null, null, null, null, null, null));
        assertTrue(created.active());

        stubActiveCount(CustomFieldServiceImpl.MAX_ACTIVE_DEFS_ENTERPRISE);
        BusinessException ex = assertThrows(BusinessException.class, () -> enterprise.createDef(CTX,
                new CustomFieldDefCreateRequest("field_over", "Over", "TEXT",
                        null, null, null, null, null, null)));
        assertEquals(409, ex.status());
        assertTrue(ex.getMessage().contains(String.valueOf(
                CustomFieldServiceImpl.MAX_ACTIVE_DEFS_ENTERPRISE)), ex.getMessage());
    }

    @Test
    void starterAndUnknownPlanQuotaBlocksAtDefault100() {
        for (String planKey : List.of("starter", "acme-custom")) {
            CustomFieldServiceImpl tiered = newServiceWithPlan(planKey);
            stubActiveCount(CustomFieldServiceImpl.MAX_ACTIVE_DEFS_PER_TENANT);
            BusinessException ex = assertThrows(BusinessException.class, () -> tiered.createDef(CTX,
                    new CustomFieldDefCreateRequest("field_over", "Over", "TEXT",
                            null, null, null, null, null, null)));
            assertEquals(409, ex.status());
            assertTrue(ex.getMessage().contains(String.valueOf(
                    CustomFieldServiceImpl.MAX_ACTIVE_DEFS_PER_TENANT)), ex.getMessage());
        }
        verify(defRepository, never()).save(any());
    }

    @Test
    void enterpriseReactivationBeyondDefaultSucceeds() {
        CustomFieldServiceImpl enterprise = newServiceWithPlan("enterprise");
        CustomFieldDef row = def("def-1", "blood_group", "TEXT", null, false, false);
        row.setActive(Boolean.FALSE);
        when(defRepository.findByIdAndTenantIdAndEntityTypeAndDeletedAtIsNull(
                eq("def-1"), eq("tenant-1"), eq("EMPLOYEE"))).thenReturn(Optional.of(row));
        stubActiveCount(CustomFieldServiceImpl.MAX_ACTIVE_DEFS_PER_TENANT);

        CustomFieldDefDTO dto = enterprise.patchDef(CTX, "def-1",
                new CustomFieldDefPatchRequest(null, null, null, null, null, null, null, Boolean.TRUE, null));

        assertTrue(dto.active());
        verify(defRepository).save(row);
    }

    // ---- key rotation (round 3) ----

    /** Encrypts one sensitive value under KEY_A through the write path; returns the stored row. */
    private CustomFieldValue encryptedRowUnderKeyA() {
        CustomFieldServiceImpl encryptedA = newServiceWithKey(KEY_A);
        stubActiveDefs(def("def-sec", "pan_card", "TEXT", null, false, true));
        stubExistingValues();
        encryptedA.putValues(SALARY_CTX, "emp-1", putRequest("pan_card", "ABCDE1234F"));
        ArgumentCaptor<CustomFieldValue> captor = ArgumentCaptor.forClass(CustomFieldValue.class);
        verify(valueRepository).save(captor.capture());
        CustomFieldValue row = captor.getValue();
        assertTrue(row.getValueText().startsWith("enc:v1:"));
        clearInvocations(valueRepository);
        return row;
    }

    private void stubTenantValues(CustomFieldValue... rows) {
        when(valueRepository.findByTenantIdAndEntityType(eq("tenant-1"), eq("EMPLOYEE")))
                .thenReturn(List.of(rows));
    }

    @Test
    void rotationRoundTripDecryptsWithNewKeyOnly() {
        CustomFieldServiceImpl serviceA = newServiceWithKey(KEY_A);
        CustomFieldValue encRow = encryptedRowUnderKeyA();
        String before = encRow.getValueText();
        CustomFieldValue plainRow = value("val-plain", "def-sec", "legacy-plain", null, null, null);
        CustomFieldValue numberRow = value("val-num", "def-num", null, new BigDecimal("42.5"), null, null);
        stubTenantValues(encRow, plainRow, numberRow);

        CustomFieldReEncryptResultDTO result = serviceA.reEncryptValues(CTX,
                new CustomFieldReEncryptRequest(KEY_A, KEY_B));

        assertEquals(1, result.updated());
        assertEquals(1, result.skippedPlain());
        assertEquals(0, result.failed());
        assertTrue(encRow.getValueText().startsWith("enc:v1:"));
        assertFalse(encRow.getValueText().equals(before), "fresh ciphertext under the new key");
        assertEquals("legacy-plain", plainRow.getValueText(), "rotation never encrypts plain values");
        assertNull(numberRow.getValueText());

        // Reads decrypt with the new key only: B reads plaintext, A degrades to masked null.
        stubActiveDefs(def("def-sec", "pan_card", "TEXT", null, false, true));
        stubExistingValues(encRow);
        CustomFieldValueDTO byB = byKey(
                newServiceWithKey(KEY_B).listValues(SALARY_CTX, "emp-1"), "pan_card");
        assertEquals("ABCDE1234F", byB.value());
        assertFalse(byB.masked());
        CustomFieldValueDTO byA = byKey(serviceA.listValues(SALARY_CTX, "emp-1"), "pan_card");
        assertNull(byA.value());
        assertTrue(byA.masked());
        assertTrue(byA.hasValue());
    }

    @Test
    void rotationWrongOldKeyAborts400WithZeroWrites() {
        CustomFieldServiceImpl serviceA = newServiceWithKey(KEY_A);
        CustomFieldValue encRow = encryptedRowUnderKeyA();
        String before = encRow.getValueText();
        CustomFieldValue plainRow = value("val-plain", "def-sec", "legacy-plain", null, null, null);
        stubTenantValues(encRow, plainRow);

        BusinessException ex = assertThrows(BusinessException.class, () -> serviceA.reEncryptValues(CTX,
                new CustomFieldReEncryptRequest(KEY_B, keyOf((byte) 0x02))));

        assertEquals(400, ex.status());
        assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorCode());
        assertTrue(ex.getMessage().contains("no values were changed"), ex.getMessage());
        verify(valueRepository, never()).save(any());
        assertEquals(before, encRow.getValueText(), "store unchanged on wrong old key");
        assertEquals("legacy-plain", plainRow.getValueText());
    }

    @Test
    void rotationCorruptRowCountedFailedAndSkippedOthersRotate() {
        CustomFieldServiceImpl serviceA = newServiceWithKey(KEY_A);
        CustomFieldValue encRow = encryptedRowUnderKeyA();
        String good = encRow.getValueText();
        int flipAt = "enc:v1:".length() + 2;
        char flipped = good.charAt(flipAt) == 'A' ? 'B' : 'A';
        String tampered = good.substring(0, flipAt) + flipped + good.substring(flipAt + 1);
        CustomFieldValue corruptRow = value("val-bad", "def-sec", tampered, null, null, null);
        CustomFieldValue plainRow = value("val-plain", "def-sec", "legacy-plain", null, null, null);
        stubTenantValues(encRow, corruptRow, plainRow);

        CustomFieldReEncryptResultDTO result = serviceA.reEncryptValues(CTX,
                new CustomFieldReEncryptRequest(KEY_A, KEY_B));

        assertEquals(1, result.updated());
        assertEquals(1, result.skippedPlain());
        assertEquals(1, result.failed());
        assertFalse(encRow.getValueText().equals(good));
        assertEquals(tampered, corruptRow.getValueText(), "corrupt ciphertext left untouched");
    }

    @Test
    void rotationPlainOnlyTenantIsNoOpSuccess() {
        CustomFieldValue plainRow = value("val-plain", "def-sec", "legacy-plain", null, null, null);
        stubTenantValues(plainRow);

        CustomFieldReEncryptResultDTO result = newServiceWithKey(KEY_A).reEncryptValues(CTX,
                new CustomFieldReEncryptRequest(KEY_A, KEY_B));

        assertEquals(0, result.updated());
        assertEquals(1, result.skippedPlain());
        assertEquals(0, result.failed());
        verify(valueRepository, never()).save(any());
    }

    @Test
    void rotationRequiresConfiguredKeyAndValidBodyKeys() {
        // No configured key on the legacy service: 400 before any load/write.
        BusinessException noKey = assertThrows(BusinessException.class, () -> service.reEncryptValues(CTX,
                new CustomFieldReEncryptRequest(KEY_A, KEY_B)));
        assertEquals(400, noKey.status());
        assertTrue(noKey.getMessage().contains("not configured"), noKey.getMessage());

        CustomFieldServiceImpl serviceA = newServiceWithKey(KEY_A);
        BusinessException badOld = assertThrows(BusinessException.class, () -> serviceA.reEncryptValues(CTX,
                new CustomFieldReEncryptRequest("not-base64!!", KEY_B)));
        assertEquals(400, badOld.status());
        assertTrue(badOld.getMessage().contains("oldKeyBase64"), badOld.getMessage());

        String sixteenBytes = Base64.getEncoder().encodeToString(new byte[16]);
        BusinessException badNew = assertThrows(BusinessException.class, () -> serviceA.reEncryptValues(CTX,
                new CustomFieldReEncryptRequest(KEY_A, sixteenBytes)));
        assertEquals(400, badNew.status());
        assertTrue(badNew.getMessage().contains("newKeyBase64"), badNew.getMessage());

        BusinessException blankOld = assertThrows(BusinessException.class, () -> serviceA.reEncryptValues(CTX,
                new CustomFieldReEncryptRequest("", KEY_B)));
        assertEquals(400, blankOld.status());

        verify(valueRepository, never()).save(any());
    }
}
