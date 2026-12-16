package com.workzenhr.modules.platformadmin.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.modules.platformadmin.domain.DemoRequest;
import com.workzenhr.modules.platformadmin.domain.PlatformAuditLog;
import com.workzenhr.modules.platformadmin.domain.Tenant;
import com.workzenhr.modules.platformadmin.infrastructure.DemoRequestRepository;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformAuditLogRepository;
import com.workzenhr.modules.platformadmin.infrastructure.TenantRepository;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DashboardServiceImplTest {

    private TenantRepository tenantRepository;
    private TenantUserRepository tenantUserRepository;
    private PlatformAuditLogRepository auditRepository;
    private DemoRequestRepository demoRepository;
    private DashboardServiceImpl service;

    @BeforeEach
    void setUp() {
        tenantRepository = mock(TenantRepository.class);
        tenantUserRepository = mock(TenantUserRepository.class);
        auditRepository = mock(PlatformAuditLogRepository.class);
        demoRepository = mock(DemoRequestRepository.class);
        service = new DashboardServiceImpl(tenantRepository, tenantUserRepository,
                auditRepository, demoRepository);
    }

    private static Tenant tenant(String id, String status, String createdAt) {
        Tenant tenant = new Tenant();
        tenant.setId(id);
        tenant.setName("Tenant " + id);
        tenant.setSlug("tenant-" + id);
        tenant.setStatus(status);
        tenant.setOwnerName("Owner");
        tenant.setOwnerEmail("owner@example.com");
        tenant.setCreatedAt(Instant.parse(createdAt));
        return tenant;
    }

    private static TenantUser tenantUser(String id, boolean deleted) {
        TenantUser user = new TenantUser();
        user.setId(id);
        user.setTenantId("t1");
        user.setEmail(id + "@example.com");
        if (deleted) {
            user.setDeletedAt(LocalDateTime.parse("2026-02-01T00:00:00"));
        }
        return user;
    }

    @Test
    void dashboardMapsRepositoryCountsOnly() {
        when(tenantRepository.countByStatus("ACTIVE")).thenReturn(3L);
        when(tenantRepository.countByStatus("SUSPENDED")).thenReturn(1L);
        when(tenantRepository.countByStatus("DELETED")).thenReturn(2L);
        when(tenantRepository.count()).thenReturn(6L);
        when(tenantRepository.countByStatusNotAndCreatedAtGreaterThanEqual(
                org.mockito.ArgumentMatchers.eq("DELETED"), any(Instant.class))).thenReturn(2L);
        when(tenantUserRepository.findAll()).thenReturn(List.of(
                tenantUser("u1", false), tenantUser("u2", false), tenantUser("u3", true)));

        Tenant recent = tenant("t9", "ACTIVE", "2026-12-01T00:00:00Z");
        when(tenantRepository.findTop6ByStatusNotOrderByCreatedAtDesc("DELETED")).thenReturn(List.of(recent));
        when(tenantRepository.findAll()).thenReturn(List.of(
                tenant("t1", "ACTIVE", "2020-01-01T00:00:00Z"),
                tenant("t2", "ACTIVE", Instant.now().minusSeconds(3600).toString()),
                tenant("t3", "DELETED", "2020-06-01T00:00:00Z")));

        PlatformAuditLog log = new PlatformAuditLog();
        log.setId("a1");
        log.setActorEmail("op@workzenhr.example");
        log.setAction("tenant.created");
        log.setEntityType("TENANT");
        log.setEntityId("t9");
        log.setSummary("Workspace created.");
        log.setCreatedAt(Instant.parse("2026-12-01T00:00:00Z"));
        when(auditRepository.findTop8ByOrderByCreatedAtDesc()).thenReturn(List.of(log));

        DemoRequest demo = new DemoRequest();
        demo.setId("d1");
        demo.setName("Lead One");
        demo.setEmail("lead@example.com");
        demo.setCompany("Acme");
        demo.setStatus("NEW");
        demo.setCreatedAt(Instant.parse("2026-12-05T00:00:00Z"));
        when(demoRepository.count()).thenReturn(7L);
        when(demoRepository.findTop5ByOrderByCreatedAtDesc()).thenReturn(List.of(demo));

        DashboardDto dashboard = service.getDashboard();

        assertEquals(4, dashboard.kpis().totalTenants());
        assertEquals(3, dashboard.kpis().activeTenants());
        assertEquals(1, dashboard.kpis().suspendedTenants());
        assertEquals(0, dashboard.kpis().trialTenants(), "billing-owned field stays 0 until billing lands");
        assertEquals(0, dashboard.kpis().totalEmployees(), "employees-owned field stays 0");
        assertEquals(2, dashboard.kpis().totalUsers(), "soft-deleted tenant user excluded");
        assertEquals(0.0, dashboard.kpis().mrr());
        assertEquals(0.0, dashboard.kpis().monthlyRevenue());
        assertEquals(2, dashboard.kpis().newThisMonth());

        assertEquals(12, dashboard.growth().size());
        assertEquals(2, dashboard.growth().get(11).tenants(), "current month includes both live tenants");
        assertEquals(0, dashboard.growth().get(11).employees());
        assertTrue(dashboard.growth().get(11).month().matches("\\d{4}-\\d{2}"));

        assertTrue(dashboard.planMix().isEmpty(), "billing-owned plan mix stays empty");
        assertEquals(1, dashboard.recentTenants().size());
        assertEquals("t9", dashboard.recentTenants().get(0).id());
        assertEquals(1, dashboard.recentAudit().size());
        assertEquals(7, dashboard.demoRequests().total());
        assertEquals(1, dashboard.demoRequests().latest().size());
        assertEquals("d1", dashboard.demoRequests().latest().get(0).id());
    }
}
