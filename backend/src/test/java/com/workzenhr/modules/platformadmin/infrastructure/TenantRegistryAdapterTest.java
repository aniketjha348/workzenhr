package com.workzenhr.modules.platformadmin.infrastructure;

import com.workzenhr.modules.platformadmin.domain.Tenant;
import com.workzenhr.platform.tenant.TenantContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.ZoneId;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TenantRegistryAdapterTest {

    private TenantRepository tenantRepository;
    private TenantRegistryAdapter adapter;

    @BeforeEach
    void setUp() {
        tenantRepository = mock(TenantRepository.class);
        adapter = new TenantRegistryAdapter(tenantRepository);
    }

    private static Tenant tenant(String id, String slug, String status, String timezone) {
        Tenant tenant = new Tenant();
        tenant.setId(id);
        tenant.setSlug(slug);
        tenant.setStatus(status);
        tenant.setTimezone(timezone);
        return tenant;
    }

    @Test
    void slugHitMapsAllFieldsWithCustomDomainAsHost() {
        Tenant acme = tenant("tenant-1", "acme", "SUSPENDED", "Asia/Kolkata");
        acme.setCustomDomain("hr.acme.com");
        when(tenantRepository.findBySlug("acme")).thenReturn(Optional.of(acme));

        Optional<TenantContext> found = adapter.findBySlug("acme");

        assertTrue(found.isPresent());
        TenantContext context = found.get();
        assertEquals("tenant-1", context.tenantId());
        assertEquals("acme", context.slug());
        assertEquals("hr.acme.com", context.host());
        assertEquals(ZoneId.of("Asia/Kolkata"), context.timezone());
        // Status carried verbatim — no ACTIVE filtering at the registry port.
        assertEquals("SUSPENDED", context.status());
    }

    @Test
    void slugHitWithoutCustomDomainUsesSlugAsHost() {
        Tenant globex = tenant("tenant-2", "globex", "ACTIVE", "Europe/London");
        when(tenantRepository.findBySlug("globex")).thenReturn(Optional.of(globex));

        TenantContext context = adapter.findBySlug("globex").orElseThrow();

        assertEquals("tenant-2", context.tenantId());
        assertEquals("globex", context.slug());
        assertEquals("globex", context.host());
        assertEquals(ZoneId.of("Europe/London"), context.timezone());
        assertEquals("ACTIVE", context.status());
    }

    @Test
    void invalidTimezoneFallsBackToUtc() {
        Tenant acme = tenant("tenant-1", "acme", "ACTIVE", "Mars/Olympus");
        when(tenantRepository.findBySlug("acme")).thenReturn(Optional.of(acme));

        TenantContext context = adapter.findBySlug("acme").orElseThrow();

        assertEquals(ZoneId.of("UTC"), context.timezone());
    }

    @Test
    void nullAndBlankTimezoneFallBackToUtc() {
        Tenant nullZone = tenant("tenant-1", "acme", "ACTIVE", null);
        when(tenantRepository.findBySlug("acme")).thenReturn(Optional.of(nullZone));
        assertEquals(ZoneId.of("UTC"), adapter.findBySlug("acme").orElseThrow().timezone());

        Tenant blankZone = tenant("tenant-2", "globex", "ACTIVE", "  ");
        when(tenantRepository.findBySlug("globex")).thenReturn(Optional.of(blankZone));
        assertEquals(ZoneId.of("UTC"), adapter.findBySlug("globex").orElseThrow().timezone());
    }

    @Test
    void hostHitViaCustomDomainUsesQueriedNormalizedHost() {
        Tenant acme = tenant("tenant-1", "acme", "ACTIVE", "Asia/Kolkata");
        acme.setCustomDomain("hr.acme.com");
        acme.setDomainVerified(true);
        when(tenantRepository.findByCustomDomain("hr.acme.com")).thenReturn(Optional.of(acme));

        Optional<TenantContext> found = adapter.findByHost("hr.acme.com");

        assertTrue(found.isPresent());
        TenantContext context = found.get();
        assertEquals("tenant-1", context.tenantId());
        assertEquals("acme", context.slug());
        assertEquals("hr.acme.com", context.host());
        assertEquals(ZoneId.of("Asia/Kolkata"), context.timezone());
        assertEquals("ACTIVE", context.status());
    }

    @Test
    void slugMissReturnsEmpty() {
        when(tenantRepository.findBySlug("unknown")).thenReturn(Optional.empty());

        assertTrue(adapter.findBySlug("unknown").isEmpty());
    }

    @Test
    void hostMissReturnsEmpty() {
        when(tenantRepository.findByCustomDomain("unknown.acme.com")).thenReturn(Optional.empty());

        assertTrue(adapter.findByHost("unknown.acme.com").isEmpty());
    }

    @Test
    void blankLookupKeysAreMissesWithoutTouchingRepository() {
        assertTrue(adapter.findBySlug(null).isEmpty());
        assertTrue(adapter.findBySlug("  ").isEmpty());
        assertTrue(adapter.findByHost(null).isEmpty());
        assertTrue(adapter.findByHost("").isEmpty());
        verifyNoInteractions(tenantRepository);
    }


    @Test
    void hostHitViaUnverifiedCustomDomainIsMiss() {
        Tenant acme = tenant("tenant-1", "acme", "ACTIVE", "Asia/Kolkata");
        acme.setCustomDomain("hr.acme.com");
        acme.setDomainVerified(false);
        when(tenantRepository.findByCustomDomain("hr.acme.com")).thenReturn(Optional.of(acme));

        assertTrue(adapter.findByHost("hr.acme.com").isEmpty());
    }

}
