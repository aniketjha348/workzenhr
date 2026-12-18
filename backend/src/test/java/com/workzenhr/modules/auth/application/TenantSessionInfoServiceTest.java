package com.workzenhr.modules.auth.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.workzenhr.platform.tenant.PlatformSettingsData;
import com.workzenhr.platform.tenant.PlatformSettingsPort;
import com.workzenhr.platform.tenant.TenantDirectoryEntry;
import com.workzenhr.platform.tenant.TenantDirectoryPort;
import com.workzenhr.platform.tenant.TenantEntitlementPort;
import com.workzenhr.platform.tenant.TenantFeatureOverridePort;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Public slug probe (signup form + platform create-tenant wizard): format and
 * reserved-name rules are answered locally, live tenants occupy their slug.
 */
class TenantSessionInfoServiceTest {

    private TenantDirectoryPort tenantDirectoryPort;
    private TenantSessionInfoService service;

    @BeforeEach
    void setUp() {
        tenantDirectoryPort = mock(TenantDirectoryPort.class);
        service = new TenantSessionInfoService(tenantDirectoryPort,
                mock(TenantEntitlementPort.class), mock(PlatformSettingsPort.class));
    }

    @Test
    void freeValidSlugIsAvailable() {
        when(tenantDirectoryPort.findBySlug("acme-hr")).thenReturn(Optional.empty());
        assertTrue(service.slugAvailabilityError("Acme-HR").isEmpty());
    }

    @Test
    void takenSlugIsRejected() {
        when(tenantDirectoryPort.findBySlug("acme"))
                .thenReturn(Optional.of(new TenantDirectoryEntry("t1", "Acme", "acme",
                        "A", "#059669", "ACTIVE")));
        Optional<String> error = service.slugAvailabilityError("acme");
        assertTrue(error.isPresent());
        assertTrue(error.get().contains("already in use"));
    }

    @Test
    void reservedSlugIsRejectedWithoutDirectoryLookup() {
        Optional<String> error = service.slugAvailabilityError("admin");
        assertTrue(error.isPresent());
        assertTrue(error.get().contains("reserved"));
    }

    @Test
    void malformedSlugsAreRejected() {
        assertEquals(true, service.slugAvailabilityError("-acme").isPresent());
        assertEquals(true, service.slugAvailabilityError("ab").isPresent());
        assertEquals(true, service.slugAvailabilityError("Acme HR").isPresent());
        assertEquals(true, service.slugAvailabilityError(null).isPresent());
    }

    @Test
    void tenantFeatureOverridesNarrowGlobalSwitchesInSessionPayload() {
        PlatformSettingsPort settings = mock(PlatformSettingsPort.class);
        when(settings.currentSettings()).thenReturn(Optional.of(new PlatformSettingsData(
                Map.of("attendance", true, "payroll", false), false, null)));
        TenantFeatureOverridePort overrides = mock(TenantFeatureOverridePort.class);
        when(overrides.overrides("t1"))
                .thenReturn(Map.of("attendance", false, "payroll", true));
        TenantSessionInfoService withOverrides = new TenantSessionInfoService(
                tenantDirectoryPort, mock(TenantEntitlementPort.class), settings);
        withOverrides.setTenantFeatureOverridePort(overrides);

        TenantSessionInfo info = withOverrides.forTenant("t1");

        // The tenant override disables attendance; it can never re-enable payroll.
        assertEquals(false, info.info().features().get("attendance"));
        assertEquals(false, info.info().features().get("payroll"));
    }

    @Test
    void tenantFeatureOverrideLookupFailureKeepsGlobalFeatures() {
        PlatformSettingsPort settings = mock(PlatformSettingsPort.class);
        when(settings.currentSettings()).thenReturn(Optional.of(new PlatformSettingsData(
                Map.of("attendance", true), false, null)));
        TenantFeatureOverridePort overrides = mock(TenantFeatureOverridePort.class);
        when(overrides.overrides("t1")).thenThrow(new IllegalStateException("tenant store down"));
        TenantSessionInfoService withOverrides = new TenantSessionInfoService(
                tenantDirectoryPort, mock(TenantEntitlementPort.class), settings);
        withOverrides.setTenantFeatureOverridePort(overrides);

        TenantSessionInfo info = withOverrides.forTenant("t1");

        assertEquals(Map.of("attendance", true), info.info().features());
    }
}
