package com.workzenhr.modules.platformadmin.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.platformadmin.domain.Tenant;
import com.workzenhr.platform.tenant.TenantOrganizationData;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Wave W: the platformadmin organization adapter maps the tenant row to
 * the foundation data record and applies only non-null editable fields on
 * save (identity fields slug/status/createdAt are never overwritten).
 */
class TenantOrganizationAdapterTest {

    private TenantRepository tenantRepository;
    private TenantOrganizationAdapter adapter;

    private static final Instant CREATED = Instant.parse("2026-01-01T00:00:00Z");

    @BeforeEach
    void setUp() {
        tenantRepository = mock(TenantRepository.class);
        adapter = new TenantOrganizationAdapter(tenantRepository);
    }

    private static Tenant tenant() {
        Tenant tenant = new Tenant();
        tenant.setId("tenant-1");
        tenant.setName("Acme Corp");
        tenant.setSlug("acme");
        tenant.setStatus("ACTIVE");
        tenant.setIndustry("IT");
        tenant.setCompanySize("11-50");
        tenant.setAbout("About Acme");
        tenant.setLogoText("AC");
        tenant.setBrandColor("#059669");
        tenant.setWeeklyOffDays(new Integer[] {0, 6});
        tenant.setTimezone("Asia/Kolkata");
        tenant.setLeaveYearType("CALENDAR");
        tenant.setLeaveYearStartMonth(1);
        tenant.setAllowCrossYearLeave(true);
        tenant.setTaxDeclarationLockDayMonth(null);
        tenant.setCreatedAt(CREATED);
        tenant.setUpdatedAt(CREATED);
        return tenant;
    }

    @Test
    void findByIdMapsAllProfileFields() {
        when(tenantRepository.findById("tenant-1")).thenReturn(Optional.of(tenant()));

        TenantOrganizationData data = adapter.findById("tenant-1").orElseThrow();

        assertEquals("tenant-1", data.tenantId());
        assertEquals("tenant-1", data.id());
        assertEquals("Acme Corp", data.name());
        assertEquals("acme", data.slug());
        assertEquals("IT", data.industry());
        assertEquals("11-50", data.companySize());
        assertEquals("About Acme", data.about());
        assertEquals("AC", data.logoText());
        assertEquals("#059669", data.brandColor());
        assertEquals(List.of(0, 6), data.weeklyOffDays());
        assertEquals("Asia/Kolkata", data.timezone());
        assertEquals("CALENDAR", data.leaveYearType());
        assertEquals(1, data.leaveYearStartMonth());
        assertEquals(true, data.allowCrossYearLeave());
        assertEquals("ACTIVE", data.status());
        assertEquals(CREATED, data.createdAt());
    }

    @Test
    void blankTenantIdIsMissWithoutRepositoryCall() {
        assertTrue(adapter.findById(null).isEmpty());
        assertTrue(adapter.findById("  ").isEmpty());
        verifyNoInteractions(tenantRepository);
    }

    @Test
    void saveAppliesNonNullEditableFieldsAndKeepsIdentity() {
        Tenant tenant = tenant();
        when(tenantRepository.findById("tenant-1")).thenReturn(Optional.of(tenant));
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(inv -> inv.getArgument(0));
        TenantOrganizationData patch = new TenantOrganizationData(
                "tenant-1", "tenant-1", "Renamed Co", "attacker-slug", null, null, null,
                null, "#111111", List.of(5, 6), "UTC", "FINANCIAL", 4, false,
                "03-31", "DELETED", Instant.parse("2030-01-01T00:00:00Z"));

        TenantOrganizationData saved = adapter.save(patch).orElseThrow();

        assertEquals("Renamed Co", tenant.getName());
        assertEquals("IT", tenant.getIndustry()); // null payload field: unchanged
        assertEquals("#111111", tenant.getBrandColor());
        assertEquals(List.of(5, 6), Arrays_list(tenant.getWeeklyOffDays()));
        assertEquals("UTC", tenant.getTimezone());
        assertEquals("FINANCIAL", tenant.getLeaveYearType());
        assertEquals(4, tenant.getLeaveYearStartMonth());
        assertEquals(false, tenant.isAllowCrossYearLeave());
        assertEquals("03-31", tenant.getTaxDeclarationLockDayMonth());
        // Identity fields are never overwritten from the payload.
        assertEquals("acme", tenant.getSlug());
        assertEquals("ACTIVE", tenant.getStatus());
        assertEquals(CREATED, tenant.getCreatedAt());
        assertNotNull(tenant.getUpdatedAt());
        // Returned data re-reads the saved row.
        assertEquals("Renamed Co", saved.name());
        assertEquals("acme", saved.slug());
        ArgumentCaptor<Tenant> captor = ArgumentCaptor.forClass(Tenant.class);
        verify(tenantRepository).save(captor.capture());
        assertEquals("tenant-1", captor.getValue().getId());
    }

    @Test
    void saveMissingTenantReturnsEmpty() {
        when(tenantRepository.findById("missing")).thenReturn(Optional.empty());
        TenantOrganizationData patch = new TenantOrganizationData(
                "missing", "missing", "X Co", null, null, null, null,
                null, null, null, null, null, null, null, null, null, null);

        assertTrue(adapter.save(patch).isEmpty());
        verify(tenantRepository, never()).save(any());
    }

    private static List<Integer> Arrays_list(Integer[] values) {
        return values == null ? null : List.of(values);
    }
}
