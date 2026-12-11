package com.workzenhr.modules.platformadmin.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.platformadmin.application.PlatformSettingsDto;
import com.workzenhr.modules.platformadmin.application.PlatformSettingsResponseDto;
import com.workzenhr.modules.platformadmin.application.PlatformSettingsService;
import com.workzenhr.platform.tenant.PlatformSettingsData;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Wave X: the foundation adapter exposes only the sanitized features +
 * maintenance slices of the platformadmin-owned settings service, and
 * reports "unavailable" (empty) when the source has no settings row.
 */
class PlatformSettingsAdapterTest {

    private static PlatformSettingsDto settings(Map<String, Boolean> features,
                                                PlatformSettingsDto.MaintenanceSettingsDto maintenance) {
        return new PlatformSettingsDto(
                "WorkZenHR", "support@example.com", "example.com",
                new PlatformSettingsDto.EmailSettingsDto("smtp", "noreply@example.com", "smtp.example.com", 587),
                new PlatformSettingsDto.NotificationSettingsDto(true, true, false),
                features,
                maintenance,
                new PlatformSettingsDto.DemoRetentionSettingsDto(true, 7, "nightly"));
    }

    @Test
    void mapsFeaturesAndMaintenanceOnly() {
        PlatformSettingsService service = mock(PlatformSettingsService.class);
        when(service.getPlatformSettings()).thenReturn(new PlatformSettingsResponseDto(settings(
                Map.of("payroll", true, "recruitment", false),
                new PlatformSettingsDto.MaintenanceSettingsDto(true, "Upgrade at 18:00."))));

        Optional<PlatformSettingsData> result = new PlatformSettingsAdapter(service).currentSettings();

        assertTrue(result.isPresent());
        assertEquals(Map.of("payroll", true, "recruitment", false), result.get().features());
        assertEquals(Boolean.TRUE, result.get().maintenanceEnabled());
        assertEquals("Upgrade at 18:00.", result.get().maintenanceMessage());
    }

    @Test
    void nullMaintenanceStaysUnsuppliedNotDisabled() {
        PlatformSettingsService service = mock(PlatformSettingsService.class);
        when(service.getPlatformSettings()).thenReturn(new PlatformSettingsResponseDto(
                settings(Map.of(), null)));

        Optional<PlatformSettingsData> result = new PlatformSettingsAdapter(service).currentSettings();

        assertTrue(result.isPresent());
        assertEquals(null, result.get().maintenanceEnabled());
        assertEquals(null, result.get().maintenanceMessage());
    }

    @Test
    void nullResponseOrSettingsIsEmpty() {
        PlatformSettingsService service = mock(PlatformSettingsService.class);
        PlatformSettingsAdapter adapter = new PlatformSettingsAdapter(service);

        when(service.getPlatformSettings()).thenReturn(null);
        assertTrue(adapter.currentSettings().isEmpty());

        when(service.getPlatformSettings()).thenReturn(new PlatformSettingsResponseDto(null));
        assertTrue(adapter.currentSettings().isEmpty());
    }
}
