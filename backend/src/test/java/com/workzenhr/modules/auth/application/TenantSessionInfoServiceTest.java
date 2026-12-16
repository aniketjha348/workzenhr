package com.workzenhr.modules.auth.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.workzenhr.platform.tenant.PlatformSettingsPort;
import com.workzenhr.platform.tenant.TenantDirectoryEntry;
import com.workzenhr.platform.tenant.TenantDirectoryPort;
import com.workzenhr.platform.tenant.TenantEntitlementPort;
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
}
