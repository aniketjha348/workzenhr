package com.workzenhr.modules.platformadmin.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.workzenhr.modules.platformadmin.domain.Tenant;
import org.junit.jupiter.api.Test;

class TenantDtoMappingTest {

    private static Tenant tenant() {
        Tenant tenant = new Tenant();
        tenant.setId("t1");
        tenant.setName("Acme");
        tenant.setSlug("acme");
        tenant.setStatus("ACTIVE");
        tenant.setOwnerName("Owner");
        tenant.setOwnerEmail("owner@example.com");
        tenant.setAbout("We build things.");
        tenant.setCustomDomain("hr.acme.com");
        tenant.setDomainVerified(true);
        return tenant;
    }

    @Test
    void plainMappingExposesAboutAndDomainVerified() {
        TenantDto dto = PlatformAdminDtos.toTenantDto(tenant());

        assertEquals("We build things.", dto.about());
        assertTrue(dto.domainVerified());
        assertEquals("hr.acme.com", dto.customDomain());
    }

    @Test
    void unverifiedAndNullAboutMapHonestly() {
        Tenant tenant = tenant();
        tenant.setAbout(null);
        tenant.setDomainVerified(false);

        TenantDto dto = PlatformAdminDtos.toTenantDto(tenant, 5L, "Professional", "professional",
                "ACTIVE", null);

        assertNull(dto.about());
        assertFalse(dto.domainVerified());
        assertEquals(5L, dto.employeeCount());
        assertEquals("Professional", dto.planName());
    }
}
