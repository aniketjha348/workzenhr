package com.workzenhr.modules.platformadmin.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.platformadmin.domain.PlatformSetting;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformAuditLogRepository;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformSettingRepository;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class PlatformSettingsServiceImplTest {

    private PlatformSettingRepository settingRepository;
    private PlatformAuditLogRepository auditRepository;
    private PlatformSettingsServiceImpl service;

    private static final PlatformActorContextDto SUPER_ADMIN =
            new PlatformActorContextDto("sa-1", "sa@workzenhr.example", "SUPER_ADMIN");

    @BeforeEach
    void setUp() {
        settingRepository = mock(PlatformSettingRepository.class);
        auditRepository = mock(PlatformAuditLogRepository.class);
        service = new PlatformSettingsServiceImpl(settingRepository, auditRepository);
        when(settingRepository.save(any(PlatformSetting.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static PlatformSetting row(String key, String value) {
        PlatformSetting row = new PlatformSetting();
        row.setId("row-" + key);
        row.setKey(key);
        row.setValue(value);
        row.setUpdatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        return row;
    }

    private static PlatformSettingsPatchDto patchWithPlatformName(String name) {
        return new PlatformSettingsPatchDto(name, null, null, null, null, null);
    }

    @Test
    void getReturnsDefaultsWhenNoRowsStored() {
        when(settingRepository.findAll()).thenReturn(List.of());

        PlatformSettingsResponseDto response = service.getPlatformSettings();

        assertEquals("WorkZen HR", response.settings().platformName());
        assertEquals(Boolean.TRUE, response.settings().features().get("attendance"));
        assertEquals(Integer.valueOf(180), response.settings().demoRetention().retentionDays());
        assertEquals("workzenhr.example", response.settings().baseDomain());
    }

    @Test
    void responseDtoExposesOnlyLiveSettingsSlices() throws Exception {
        when(settingRepository.findAll()).thenReturn(List.of());

        PlatformSettingsResponseDto response = service.getPlatformSettings();

        List<String> components = Arrays.stream(PlatformSettingsDto.class.getRecordComponents())
                .map(component -> component.getName()).toList();
        assertEquals(List.of("platformName", "supportEmail", "baseDomain", "features",
                "maintenance", "demoRetention"), components);
        String json = new ObjectMapper().writeValueAsString(response);
        assertFalse(json.contains("\"email\""));
        assertFalse(json.contains("\"notifications\""));
        assertFalse(json.contains("leaveEmails"));
        assertFalse(json.contains("weeklyDigest"));
    }

    @Test
    void legacyStoredEmailAndNotificationRowsAreIgnoredOnRead() {
        when(settingRepository.findAll()).thenReturn(List.of(
                row("platformName", "\"Acme HR\""),
                row("email", "{\"driver\":\"smtp\",\"from\":\"no-reply@acme.example\"}"),
                row("notifications", "{\"leaveEmails\":false,\"weeklyDigest\":true}")));

        PlatformSettingsResponseDto response = service.getPlatformSettings();

        assertEquals("Acme HR", response.settings().platformName());
        assertEquals("support@workzenhr.example", response.settings().supportEmail());
    }

    @Test
    void patchCreatesNewRowWhenKeyMissing() {
        PlatformSetting stored = row("platformName", "\"Acme HR\"");
        when(settingRepository.findByKey("platformName")).thenReturn(Optional.empty());
        when(settingRepository.findAll()).thenReturn(List.of(stored));

        PlatformSettingsResponseDto response = service.updatePlatformSettings(
                SUPER_ADMIN, patchWithPlatformName("Acme HR"), "203.0.113.7");

        ArgumentCaptor<PlatformSetting> captor = ArgumentCaptor.forClass(PlatformSetting.class);
        verify(settingRepository).save(captor.capture());
        assertEquals("platformName", captor.getValue().getKey());
        assertEquals("\"Acme HR\"", captor.getValue().getValue());
        assertEquals("sa-1", captor.getValue().getUpdatedById());
        assertEquals("Acme HR", response.settings().platformName());
    }

    @Test
    void patchUpdatesExistingRowInPlace() {
        PlatformSetting existing = row("supportEmail", "\"old@workzenhr.example\"");
        when(settingRepository.findByKey("supportEmail")).thenReturn(Optional.of(existing));
        when(settingRepository.findAll()).thenReturn(List.of(existing));

        PlatformSettingsResponseDto response = service.updatePlatformSettings(
                SUPER_ADMIN,
                new PlatformSettingsPatchDto(null, "help@acme.example", null, null, null, null),
                null);

        assertEquals("row-supportEmail", existing.getId());
        assertTrue(existing.getValue().contains("help@acme.example"));
        assertEquals("sa-1", existing.getUpdatedById());
        assertEquals("help@acme.example", response.settings().supportEmail());
        verify(settingRepository).save(existing);
    }

    @Test
    void patchUpsertsNestedSliceAsJsonObject() {
        PlatformSetting stored = row("maintenance", "{\"enabled\":true}");
        when(settingRepository.findByKey("maintenance")).thenReturn(Optional.empty());
        when(settingRepository.findAll()).thenReturn(List.of(stored));

        PlatformSettingsResponseDto response = service.updatePlatformSettings(
                SUPER_ADMIN,
                new PlatformSettingsPatchDto(null, null, null, null,
                        new PlatformSettingsPatchDto.MaintenancePatchDto(true, null),
                        null),
                null);

        ArgumentCaptor<PlatformSetting> captor = ArgumentCaptor.forClass(PlatformSetting.class);
        verify(settingRepository).save(captor.capture());
        assertEquals("maintenance", captor.getValue().getKey());
        // Null nested fields are omitted from stored JSON (TS JSON.stringify parity).
        assertTrue(captor.getValue().getValue().contains("\"enabled\":true"));
        assertFalse(captor.getValue().getValue().contains("message"));
        assertEquals(Boolean.TRUE, response.settings().maintenance().enabled());
        // Omitted slice fields fall back to defaults on read.
        assertEquals("We are performing scheduled maintenance. Please check back shortly.",
                response.settings().maintenance().message());
    }

    @Test
    void patchWithFeaturesMapStoresWholeMap() {
        PlatformSetting stored = row("features", "{\"payroll\":false}");
        when(settingRepository.findByKey("features")).thenReturn(Optional.empty());
        when(settingRepository.findAll()).thenReturn(List.of(stored));

        PlatformSettingsResponseDto response = service.updatePlatformSettings(
                SUPER_ADMIN,
                new PlatformSettingsPatchDto(null, null, null,
                        Map.of("payroll", false), null, null),
                null);

        assertEquals(Boolean.FALSE, response.settings().features().get("payroll"));
        assertEquals(Boolean.TRUE, response.settings().features().get("leave"));
    }

    @Test
    void emptyPatchIsRejected() {
        PlatformSettingsPatchDto empty =
                new PlatformSettingsPatchDto(null, null, null, null, null, null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.updatePlatformSettings(SUPER_ADMIN, empty, null));

        assertEquals(400, ex.status());
        assertEquals("At least one settings slice must be provided.", ex.getMessage());
        verify(settingRepository, never()).save(any());
    }

    @Test
    void patchWithOnlyRemovedSlicesIsRejected() throws Exception {
        ObjectMapper lenient = JsonMapper.builder().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
        PlatformSettingsPatchDto legacy = lenient.readValue(
                "{\"email\":{\"driver\":\"smtp\",\"from\":\"a@b.test\"},"
                        + "\"notifications\":{\"leaveEmails\":false}}",
                PlatformSettingsPatchDto.class);
        assertNull(legacy.platformName());
        assertNull(legacy.baseDomain());
        assertNull(legacy.features());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.updatePlatformSettings(SUPER_ADMIN, legacy, null));

        assertEquals(400, ex.status());
        assertEquals("At least one settings slice must be provided.", ex.getMessage());
        verify(settingRepository, never()).save(any());
    }
}
