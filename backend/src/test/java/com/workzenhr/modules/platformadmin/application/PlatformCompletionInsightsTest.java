package com.workzenhr.modules.platformadmin.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.infrastructure.SessionRepository;
import com.workzenhr.modules.auth.infrastructure.TenantRoleRepository;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.modules.platformadmin.domain.DemoRequest;
import com.workzenhr.modules.platformadmin.domain.Tenant;
import com.workzenhr.modules.platformadmin.infrastructure.DemoRequestRepository;
import com.workzenhr.modules.platformadmin.infrastructure.InMemoryApiErrorRecorder;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformAuditLogRepository;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformSettingRepository;
import com.workzenhr.modules.platformadmin.infrastructure.TenantRepository;
import com.workzenhr.modules.auth.application.PasswordHasher;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import com.workzenhr.platform.tenant.TenantEntitlementPort;
import com.workzenhr.platform.worker.application.DailyOpsSummary;
import com.workzenhr.platform.worker.application.JobQueuePort;
import com.workzenhr.platform.worker.application.WorkerJobResult;
import com.workzenhr.platform.worker.infrastructure.JobQueueExecution;
import com.workzenhr.platform.worker.infrastructure.LastWorkerRun;
import com.workzenhr.platform.worker.infrastructure.WorkerScheduler;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

/**
 * Platform console cross-module projections: dashboard KPIs/plan mix/growth,
 * monitoring health+usage+recent errors, tenant directory planKey filter and
 * tenant detail stats/payments/audit trail, all backed by the insights reader.
 */
class PlatformCompletionInsightsTest {

    private static Tenant tenant(String id, String status, Instant createdAt) {
        Tenant tenant = new Tenant();
        tenant.setId(id);
        tenant.setName("Acme " + id);
        tenant.setSlug("acme-" + id);
        tenant.setStatus(status);
        tenant.setOwnerName("Owner " + id);
        tenant.setOwnerEmail("owner@" + id + ".example");
        tenant.setCreatedAt(createdAt);
        return tenant;
    }

    private static PlatformInsightsReader.SubscriptionInfo sub(String tenantId, String planKey,
                                                               String planName, String status) {
        return new PlatformInsightsReader.SubscriptionInfo(
                tenantId, planName, planKey, status, "MONTHLY", 10, 249, 2490,
                Instant.parse("2026-12-31T00:00:00Z"));
    }

    /** In-memory fake reader with configurable values and a failure switch. */
    private static final class FakeReader implements PlatformInsightsReader {
        Map<String, Long> employees = new LinkedHashMap<>();
        List<EmployeeBirth> births = new ArrayList<>();
        long liveUsers = 0;
        long trialSubs = 0;
        double mrr = 0;
        double revenue = 0;
        List<PlanMixRow> mix = new ArrayList<>();
        Map<String, SubscriptionInfo> subs = new LinkedHashMap<>();
        List<PaymentInfo> payments = new ArrayList<>();
        ContentCounts content = ContentCounts.ZERO;
        Map<String, ContentCounts> contentByTenant = new LinkedHashMap<>();
        Instant lastAudit = null;
        List<TenantAuditInfo> audits = new ArrayList<>();
        long dbSize = 0;
        boolean failAll = false;
        boolean failAudit = false;
        EmployeeStatus employeeStatus = null;

        @Override
        public Map<String, Long> liveEmployeesByTenant() {
            if (failAll) {
                throw new IllegalStateException("db down");
            }
            return employees;
        }

        @Override
        public List<EmployeeBirth> liveEmployeeBirths() {
            return births;
        }

        @Override
        public long countLiveTenantUsers() {
            return liveUsers;
        }

        @Override
        public long countTrialSubscriptions() {
            return trialSubs;
        }

        @Override
        public double mrrRupees() {
            return mrr;
        }

        @Override
        public double paidRevenueSince(Instant since) {
            return revenue;
        }

        @Override
        public List<PlanMixRow> planMix() {
            return mix;
        }

        @Override
        public Map<String, SubscriptionInfo> subscriptionsByTenant(Collection<String> tenantIds) {
            if (tenantIds != null && !tenantIds.isEmpty()) {
                Map<String, SubscriptionInfo> filtered = new LinkedHashMap<>();
                for (String id : tenantIds) {
                    if (subs.containsKey(id)) {
                        filtered.put(id, subs.get(id));
                    }
                }
                return filtered;
            }
            return subs;
        }

        @Override
        public List<PaymentInfo> recentPayments(String tenantId, int limit) {
            return payments;
        }

        @Override
        public ContentCounts contentCounts(String tenantId) {
            return content;
        }

        @Override
        public Map<String, ContentCounts> contentCountsByTenant() {
            return contentByTenant;
        }

        @Override
        public Instant lastTenantAuditActivity(String tenantId) {
            return lastAudit;
        }

        @Override
        public List<TenantAuditInfo> recentTenantAudit(String tenantId, int limit) {
            if (failAudit) {
                throw new IllegalStateException("audit table unavailable");
            }
            return audits;
        }

        @Override
        public long databaseSizeBytes() {
            return dbSize;
        }

        @Override
        public EmployeeStatus employeeStatus(String tenantId, String employeeId) {
            return employeeStatus;
        }
    }

    // ---------- Dashboard ----------

    private static DashboardServiceImpl dashboard(TenantRepository tenantRepo,
                                                  TenantUserRepository tenantUserRepo,
                                                  PlatformAuditLogRepository auditRepo,
                                                  DemoRequestRepository demoRepo,
                                                  PlatformInsightsReader reader) {
        DashboardServiceImpl service = new DashboardServiceImpl(tenantRepo, tenantUserRepo,
                auditRepo, demoRepo);
        service.setInsightsReader(reader);
        return service;
    }

    @Test
    void dashboardFillsKpisPlanMixGrowthAndRecentTenantEnrichment() {
        TenantRepository tenantRepo = mock(TenantRepository.class);
        TenantUserRepository userRepo = mock(TenantUserRepository.class);
        PlatformAuditLogRepository auditRepo = mock(PlatformAuditLogRepository.class);
        DemoRequestRepository demoRepo = mock(DemoRequestRepository.class);

        YearMonth now = YearMonth.now(ZoneOffset.UTC);
        Instant tenantCreated = now.minusMonths(6).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        Tenant t1 = tenant("t1", "ACTIVE", tenantCreated);
        when(tenantRepo.countByStatus("ACTIVE")).thenReturn(2L);
        when(tenantRepo.countByStatus("SUSPENDED")).thenReturn(1L);
        when(tenantRepo.countByStatus("DELETED")).thenReturn(1L);
        when(tenantRepo.count()).thenReturn(4L);
        when(tenantRepo.countByStatusNotAndCreatedAtGreaterThanEqual(eq("DELETED"), any(Instant.class)))
                .thenReturn(1L);
        when(tenantRepo.findTop6ByStatusNotOrderByCreatedAtDesc("DELETED")).thenReturn(List.of(t1));
        when(tenantRepo.findAllByStatusNotOrderByCreatedAtAsc("DELETED")).thenReturn(List.of(t1));
        when(auditRepo.findTop8ByOrderByCreatedAtDesc()).thenReturn(List.of());
        when(demoRepo.count()).thenReturn(0L);
        when(demoRepo.findTop5ByOrderByCreatedAtDesc()).thenReturn(List.of());

        FakeReader reader = new FakeReader();
        reader.employees.put("t1", 4L);
        reader.employees.put("t2", 1L);
        Instant employeeCreated = now.minusMonths(2).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        reader.births.add(new PlatformInsightsReader.EmployeeBirth("t1", employeeCreated));
        reader.liveUsers = 9;
        reader.trialSubs = 2;
        reader.mrr = 1234.5;
        reader.revenue = 50000.25;
        reader.mix.add(new PlatformInsightsReader.PlanMixRow("professional", "Professional", 3L));
        reader.subs.put("t1", sub("t1", "professional", "Professional", "ACTIVE"));

        DashboardDto dashboard = dashboard(tenantRepo, userRepo, auditRepo, demoRepo, reader).getDashboard();

        DashboardDto.KpisDto kpis = dashboard.kpis();
        assertEquals(2, kpis.trialTenants());
        assertEquals(5, kpis.totalEmployees());
        assertEquals(9, kpis.totalUsers());
        assertEquals(1234.5, kpis.mrr(), 0.001);
        assertEquals(50000.25, kpis.monthlyRevenue(), 0.001);

        assertEquals(1, dashboard.planMix().size());
        assertEquals("professional", dashboard.planMix().get(0).planKey());
        assertEquals("Professional", dashboard.planMix().get(0).planName());
        assertEquals(3, dashboard.planMix().get(0).count());

        // Growth: current month has 1 tenant and 1 employee (both created before next month start).
        assertEquals(12, dashboard.growth().size());
        assertEquals(1, dashboard.growth().get(11).tenants());
        assertEquals(1, dashboard.growth().get(11).employees());

        TenantDto recent = dashboard.recentTenants().get(0);
        assertEquals(4L, recent.employeeCount());
        assertEquals("professional", recent.planKey());
        assertEquals("Professional", recent.planName());
        assertEquals("ACTIVE", recent.subscriptionStatus());
        assertNotNull(recent.currentPeriodEnd());
    }

    @Test
    void dashboardDegradesToZerosWhenReaderFails() {
        TenantRepository tenantRepo = mock(TenantRepository.class);
        TenantUserRepository userRepo = mock(TenantUserRepository.class);
        PlatformAuditLogRepository auditRepo = mock(PlatformAuditLogRepository.class);
        DemoRequestRepository demoRepo = mock(DemoRequestRepository.class);
        when(tenantRepo.countByStatus("ACTIVE")).thenReturn(1L);
        when(tenantRepo.countByStatus("SUSPENDED")).thenReturn(0L);
        when(tenantRepo.countByStatus("DELETED")).thenReturn(0L);
        when(tenantRepo.count()).thenReturn(1L);
        when(tenantRepo.countByStatusNotAndCreatedAtGreaterThanEqual(eq("DELETED"), any())).thenReturn(0L);
        when(tenantRepo.findCreatedAtByStatusNot("DELETED")).thenReturn(List.of());
        when(tenantRepo.findTop6ByStatusNotOrderByCreatedAtDesc("DELETED")).thenReturn(List.of());
        when(auditRepo.findTop8ByOrderByCreatedAtDesc()).thenReturn(List.of());
        when(demoRepo.count()).thenReturn(0L);
        when(demoRepo.findTop5ByOrderByCreatedAtDesc()).thenReturn(List.of());
        when(userRepo.countByDeletedAtIsNull()).thenReturn(3L);

        FakeReader reader = new FakeReader();
        reader.failAll = true;
        DashboardServiceImpl service = dashboard(tenantRepo, userRepo, auditRepo, demoRepo, reader);
        service.setInsightsReader(reader);

        // liveEmployeesByTenant throws -> counted as empty; other calls return 0.
        DashboardDto dashboard = service.getDashboard();
        assertEquals(0, dashboard.kpis().totalEmployees());
        assertEquals(0, dashboard.kpis().trialTenants());
        assertEquals(0.0, dashboard.kpis().mrr());
        assertTrue(dashboard.planMix().isEmpty());
    }

    // ---------- Monitoring ----------

    @Test
    void monitoringReportsRealUsageDatabaseSizeAndRecentErrors() {
        TenantRepository tenantRepo = mock(TenantRepository.class);
        TenantUserRepository userRepo = mock(TenantUserRepository.class);
        DemoRequestRepository demoRepo = mock(DemoRequestRepository.class);
        SessionRepository sessionRepo = mock(SessionRepository.class);

        Tenant t1 = tenant("t1", "ACTIVE", Instant.parse("2026-01-01T00:00:00Z"));
        Tenant t2 = tenant("t2", "SUSPENDED", Instant.parse("2026-02-01T00:00:00Z"));
        when(tenantRepo.countByStatusNot("DELETED")).thenReturn(2L);
        when(tenantRepo.findAllByStatusNotOrderByCreatedAtAsc("DELETED")).thenReturn(List.of(t1, t2));
        when(sessionRepo.countByRevokedAtIsNullAndExpiresAtAfter(any(LocalDateTime.class))).thenReturn(7L);
        when(userRepo.countByTenantIdAndDeletedAtIsNull("t1")).thenReturn(5L);
        when(userRepo.countByTenantIdAndDeletedAtIsNull("t2")).thenReturn(1L);
        when(demoRepo.findTop50ByOrderByCreatedAtDesc()).thenReturn(List.of());

        FakeReader reader = new FakeReader();
        reader.dbSize = 9000L;
        reader.contentByTenant.put("t1", new PlatformInsightsReader.ContentCounts(4, 10, 1000));
        reader.contentByTenant.put("t2", new PlatformInsightsReader.ContentCounts(2, 0, 500));

        InMemoryApiErrorRecorder recorder = new InMemoryApiErrorRecorder();
        recorder.record("GET", "/api/v1/tenant/employees", "INTERNAL", "boom");

        MonitoringServiceImpl service = new MonitoringServiceImpl(tenantRepo, userRepo, demoRepo, sessionRepo);
        service.setInsightsReader(reader);
        service.setApiErrorRecorder(recorder);

        MonitoringDto monitoring = service.getMonitoring();

        assertEquals(9000L, monitoring.health().dbSizeBytes());
        assertEquals(7L, monitoring.health().activeSessions());
        assertEquals(2L, monitoring.health().tenantCount());
        assertEquals(6L, monitoring.health().employeeCount());

        assertEquals(2, monitoring.tenantUsage().size());
        MonitoringDto.TenantUsageDto first = monitoring.tenantUsage().get(0);
        assertEquals("t1", first.tenantId());
        assertEquals(4L, first.employees());
        assertEquals(5L, first.users());
        assertEquals(10L, first.attendanceRecords());
        assertEquals(1000L, first.storageBytes());

        assertEquals(1, monitoring.recentErrors().size());
        assertEquals("GET", monitoring.recentErrors().get(0).method());
        assertEquals("/api/v1/tenant/employees", monitoring.recentErrors().get(0).path());
        assertEquals("INTERNAL", monitoring.recentErrors().get(0).code());
        assertEquals("boom", monitoring.recentErrors().get(0).message());
    }

    @Test
    void monitoringFallsBackToEmptyUsageWithoutReader() {
        TenantRepository tenantRepo = mock(TenantRepository.class);
        TenantUserRepository userRepo = mock(TenantUserRepository.class);
        DemoRequestRepository demoRepo = mock(DemoRequestRepository.class);
        SessionRepository sessionRepo = mock(SessionRepository.class);
        when(tenantRepo.countByStatusNot("DELETED")).thenReturn(0L);
        when(tenantRepo.findAllByStatusNotOrderByCreatedAtAsc("DELETED")).thenReturn(List.of());
        when(sessionRepo.countByRevokedAtIsNullAndExpiresAtAfter(any(LocalDateTime.class))).thenReturn(0L);
        when(demoRepo.findTop50ByOrderByCreatedAtDesc()).thenReturn(List.of());

        MonitoringDto monitoring = new MonitoringServiceImpl(tenantRepo, userRepo, demoRepo, sessionRepo)
                .getMonitoring();

        assertEquals(0L, monitoring.health().dbSizeBytes());
        assertEquals(0L, monitoring.health().employeeCount());
        assertTrue(monitoring.tenantUsage().isEmpty());
        assertTrue(monitoring.recentErrors().isEmpty());
    }

    // ---------- Tenant directory + detail ----------

    private static TenantServiceImpl tenantService(TenantRepository tenantRepo,
                                                   PlatformAuditLogRepository auditRepo,
                                                   TenantUserRepository userRepo,
                                                   TenantRoleRepository roleRepo,
                                                   TenantEntitlementPort entitlementPort,
                                                   PlatformInsightsReader reader) {
        TenantServiceImpl service = new TenantServiceImpl(tenantRepo, auditRepo, userRepo, roleRepo,
                mock(SessionRepository.class), mock(PasswordHasher.class),
                mock(PlatformSettingRepository.class), entitlementPort, (EmployeeDirectoryPort) null);
        service.setInsightsReader(reader);
        return service;
    }

    @Test
    void listTenantsFiltersByPlanKeyAndEnrichesRows() {
        TenantRepository tenantRepo = mock(TenantRepository.class);
        Tenant t1 = tenant("t1", "ACTIVE", Instant.parse("2026-01-01T00:00:00Z"));
        when(tenantRepo.findByStatusNotAndSearchPatternInIds(
                eq(java.util.Set.of("t1")), eq("DELETED"), anyString(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(t1)));

        FakeReader reader = new FakeReader();
        reader.subs.put("t1", sub("t1", "professional", "Professional", "ACTIVE"));
        reader.subs.put("t2", sub("t2", "starter", "Starter", "TRIAL"));
        reader.employees.put("t1", 6L);

        TenantServiceImpl service = tenantService(tenantRepo, mock(PlatformAuditLogRepository.class),
                mock(TenantUserRepository.class), mock(TenantRoleRepository.class), null, reader);

        ListResponseDto<TenantDto> response = service.listTenants(
                new TenantListQueryDto(null, null, "professional", 1, 15));

        assertEquals(1, response.rows().size());
        TenantDto row = response.rows().get(0);
        assertEquals("t1", row.id());
        assertEquals(6L, row.employeeCount());
        assertEquals("professional", row.planKey());
        assertEquals("Professional", row.planName());
        assertEquals("ACTIVE", row.subscriptionStatus());
        verify(tenantRepo, never()).findByStatusNotAndSearchPattern(anyString(), anyString(), any());
        verify(tenantRepo, never()).findByStatusAndSearchPattern(anyString(), anyString(), any());
    }

    @Test
    void listTenantsWithUnknownPlanKeyReturnsEmptyWithoutQuerying() {
        TenantRepository tenantRepo = mock(TenantRepository.class);
        FakeReader reader = new FakeReader();
        reader.subs.put("t1", sub("t1", "starter", "Starter", "ACTIVE"));
        TenantServiceImpl service = tenantService(tenantRepo, mock(PlatformAuditLogRepository.class),
                mock(TenantUserRepository.class), mock(TenantRoleRepository.class), null, reader);

        ListResponseDto<TenantDto> response = service.listTenants(
                new TenantListQueryDto(null, null, "enterprise", 1, 15));

        assertTrue(response.rows().isEmpty());
        assertEquals(0, response.total());
        verify(tenantRepo, never()).findByStatusNotAndSearchPattern(anyString(), anyString(), any());
        verify(tenantRepo, never()).findByStatusNotAndSearchPatternInIds(any(), anyString(), anyString(), any());
    }

    @Test
    void tenantDetailFillsStatsPaymentsAndTenantAuditTrail() {
        TenantRepository tenantRepo = mock(TenantRepository.class);
        TenantUserRepository userRepo = mock(TenantUserRepository.class);
        TenantRoleRepository roleRepo = mock(TenantRoleRepository.class);
        PlatformAuditLogRepository auditRepo = mock(PlatformAuditLogRepository.class);
        Tenant t1 = tenant("t1", "ACTIVE", Instant.parse("2026-01-01T00:00:00Z"));
        when(tenantRepo.findById("t1")).thenReturn(Optional.of(t1));
        when(userRepo.findByTenantIdAndDeletedAtIsNullOrderByCreatedAtAsc("t1")).thenReturn(List.of());

        TenantEntitlementPort entitlement = mock(TenantEntitlementPort.class);
        when(entitlement.findByTenantId("t1")).thenReturn(Optional.of(new TenantEntitlementPort.Entitlement(
                "sub-1", "plan-1", "Professional", "professional", "ACTIVE", "MONTHLY", 10,
                Instant.parse("2026-01-01T00:00:00Z"), null,
                Instant.parse("2026-12-31T00:00:00Z"), null)));

        FakeReader reader = new FakeReader();
        reader.content = new PlatformInsightsReader.ContentCounts(5, 12, 2048);
        Instant auditAt = Instant.parse("2026-12-10T09:00:00Z");
        reader.lastAudit = auditAt;
        reader.audits.add(new PlatformInsightsReader.TenantAuditInfo(
                "a1", "hr@acme.example", "ADMIN", "employee.created", "EMPLOYEE", "emp-1",
                "Employee created.", auditAt));
        reader.payments.add(new PlatformInsightsReader.PaymentInfo(
                "pay-1", "t1", "INV-001", new BigDecimal("2490.00"), "INR", "PAID", "UPI",
                "RAZORPAY", "pay_ref", 12, 2026, null,
                Instant.parse("2026-12-01T10:00:00Z"), Instant.parse("2026-12-01T09:00:00Z"),
                10, "Professional"));

        TenantServiceImpl service = tenantService(tenantRepo, auditRepo, userRepo, roleRepo, entitlement, reader);

        TenantDetailDto detail = service.getTenantDetail("t1");

        assertEquals(5L, detail.stats().employees());
        assertEquals(12L, detail.stats().attendanceRecords());
        assertEquals(2048L, detail.stats().storageBytes());
        assertEquals(auditAt, detail.stats().lastActivityAt());
        assertEquals(5L, detail.tenant().employeeCount());
        assertEquals("professional", detail.tenant().planKey());
        assertEquals("Professional", detail.tenant().planName());
        assertEquals("ACTIVE", detail.tenant().subscriptionStatus());
        assertNotNull(detail.subscription());
        assertEquals(1, detail.payments().size());
        TenantPaymentSummaryDto payment = detail.payments().get(0);
        assertEquals("pay-1", payment.id());
        assertEquals("INV-001", payment.invoiceNumber());
        assertEquals(0, new BigDecimal("2490.00").compareTo(payment.amount()));
        assertEquals("PAID", payment.status());
        assertEquals(10, payment.seats());
        assertEquals("Professional", payment.planName());
        assertEquals(1, detail.auditLogs().size());
        assertEquals("employee.created", detail.auditLogs().get(0).action());
        assertEquals("a1", detail.auditLogs().get(0).id());
        verify(auditRepo, never()).findAllByEntityTypeAndEntityIdOrderByCreatedAtDesc(anyString(), anyString());
    }

    @Test
    void resetAdminRefusesDeletedOrExitedLinkedEmployeeAndAllowsLiveEmployee() {
        TenantRepository tenantRepo = mock(TenantRepository.class);
        TenantUserRepository userRepo = mock(TenantUserRepository.class);
        PlatformAuditLogRepository auditRepo = mock(PlatformAuditLogRepository.class);
        com.workzenhr.modules.auth.application.PasswordHasher hasher =
                mock(com.workzenhr.modules.auth.application.PasswordHasher.class);
        when(hasher.hash(anyString())).thenReturn("hashed");
        Tenant t1 = tenant("t1", "ACTIVE", Instant.parse("2026-01-01T00:00:00Z"));
        when(tenantRepo.findById("t1")).thenReturn(Optional.of(t1));
        com.workzenhr.modules.auth.domain.TenantUser user =
                new com.workzenhr.modules.auth.domain.TenantUser();
        user.setId("u1");
        user.setTenantId("t1");
        user.setEmail("emp@acme.example");
        user.setRole("EMPLOYEE");
        user.setEmployeeId("emp-1");
        when(userRepo.findById("u1")).thenReturn(Optional.of(user));

        FakeReader reader = new FakeReader();
        TenantServiceImpl service = new TenantServiceImpl(tenantRepo, auditRepo, userRepo,
                mock(TenantRoleRepository.class), mock(SessionRepository.class), hasher,
                mock(PlatformSettingRepository.class));
        service.setInsightsReader(reader);
        ResetTenantAdminRequestDto body = new ResetTenantAdminRequestDto("u1");

        reader.employeeStatus = new PlatformInsightsReader.EmployeeStatus(true, "ACTIVE");
        BusinessException deleted = assertThrows(BusinessException.class,
                () -> service.resetTenantAdmin(SUPER_ADMIN, "t1", body, "127.0.0.1"));
        assertEquals("EMPLOYEE_DELETED", deleted.errorCode());
        assertEquals(409, deleted.status());

        reader.employeeStatus = new PlatformInsightsReader.EmployeeStatus(false, "EXITED");
        BusinessException exited = assertThrows(BusinessException.class,
                () -> service.resetTenantAdmin(SUPER_ADMIN, "t1", body, "127.0.0.1"));
        assertEquals("ACCOUNT_EXITED", exited.errorCode());
        assertEquals(403, exited.status());

        reader.employeeStatus = new PlatformInsightsReader.EmployeeStatus(false, "ACTIVE");
        TempPasswordDto reset = service.resetTenantAdmin(SUPER_ADMIN, "t1", body, "127.0.0.1");
        assertNotNull(reset.tempPassword());
        assertTrue(user.getMustChangePassword());
    }

    private static final PlatformActorContextDto SUPER_ADMIN =
            new PlatformActorContextDto("sa-1", "sa@workzenhr.example", "SUPER_ADMIN");

    @Test
    void tenantDetailFallsBackToPlatformAuditWhenReaderFails() {
        TenantRepository tenantRepo = mock(TenantRepository.class);
        TenantUserRepository userRepo = mock(TenantUserRepository.class);
        TenantRoleRepository roleRepo = mock(TenantRoleRepository.class);
        PlatformAuditLogRepository auditRepo = mock(PlatformAuditLogRepository.class);
        Tenant t1 = tenant("t1", "ACTIVE", Instant.parse("2026-01-01T00:00:00Z"));
        when(tenantRepo.findById("t1")).thenReturn(Optional.of(t1));
        when(userRepo.findByTenantIdAndDeletedAtIsNullOrderByCreatedAtAsc("t1")).thenReturn(List.of());
        when(auditRepo.findAllByEntityTypeAndEntityIdOrderByCreatedAtDesc("TENANT", "t1"))
                .thenReturn(List.of());
        FakeReader reader = new FakeReader();
        reader.failAudit = true;

        TenantDetailDto detail = tenantService(tenantRepo, auditRepo, userRepo, roleRepo, null, reader)
                .getTenantDetail("t1");

        assertNull(detail.tenant().planKey());
        assertEquals(0L, detail.stats().attendanceRecords());
        assertTrue(detail.payments().isEmpty());
        assertTrue(detail.auditLogs().isEmpty());
        verify(auditRepo).findAllByEntityTypeAndEntityIdOrderByCreatedAtDesc("TENANT", "t1");
    }

    // ---------- Monitoring: queue + worker telemetry ----------

    private static MonitoringServiceImpl bareMonitoringService() {
        TenantRepository tenantRepo = mock(TenantRepository.class);
        TenantUserRepository userRepo = mock(TenantUserRepository.class);
        DemoRequestRepository demoRepo = mock(DemoRequestRepository.class);
        SessionRepository sessionRepo = mock(SessionRepository.class);
        when(tenantRepo.countByStatusNot("DELETED")).thenReturn(0L);
        when(tenantRepo.findAllByStatusNotOrderByCreatedAtAsc("DELETED")).thenReturn(List.of());
        when(sessionRepo.countByRevokedAtIsNullAndExpiresAtAfter(any(LocalDateTime.class))).thenReturn(0L);
        when(demoRepo.findTop50ByOrderByCreatedAtDesc()).thenReturn(List.of());
        return new MonitoringServiceImpl(tenantRepo, userRepo, demoRepo, sessionRepo);
    }

    @Test
    void monitoringReportsQueueDeadLettersAndLastWorkerRuns() throws Exception {
        JobQueueExecution execution = mock(JobQueueExecution.class);
        JobQueuePort queue = mock(JobQueuePort.class);
        when(execution.queue()).thenReturn(queue);
        when(queue.depths()).thenReturn(Map.of("pending", 4L, "processing", 1L, "dead", 2L));
        Instant deadEnqueued = Instant.parse("2026-12-20T01:00:00Z");
        when(queue.deadLetters(5)).thenReturn(List.of(new JobQueuePort.JobEnvelope(
                "dead-1", "leave-accrual", "scheduled", deadEnqueued, 3, "t1")));

        JobQueuePort.JobEnvelope job = new JobQueuePort.JobEnvelope(
                "job-1", "leave-accrual", "manual", Instant.parse("2026-12-21T01:00:00Z"), 0, "t1");
        WorkerJobResult jobResult = WorkerJobResult.fail(
                "leave-accrual", "boom", Instant.parse("2026-12-21T01:01:00Z"));
        Instant queuedFinished = Instant.parse("2026-12-21T01:02:00Z");
        when(execution.getLastRun()).thenReturn(Optional.of(
                new JobQueueExecution.LastQueuedRun(job, jobResult, queuedFinished)));

        WorkerScheduler scheduler = mock(WorkerScheduler.class);
        Instant workerStarted = Instant.parse("2026-12-21T01:59:59Z");
        WorkerJobResult daily = WorkerJobResult.ok(
                "daily-ops", "1 handler(s)", Instant.parse("2026-12-21T02:00:00Z"));
        DailyOpsSummary summary = new DailyOpsSummary(List.of(daily), workerStarted, daily.finishedAt());
        when(scheduler.getLastRun()).thenReturn(Optional.of(
                new LastWorkerRun(summary, daily, workerStarted, "scheduled")));

        MonitoringServiceImpl service = bareMonitoringService();
        service.setJobQueueExecution(execution);
        service.setWorkerScheduler(scheduler);

        MonitoringDto monitoring = service.getMonitoring();

        MonitoringDto.QueueDto queueDto = monitoring.queue();
        assertTrue(queueDto.available());
        assertEquals(4L, queueDto.pending());
        assertEquals(1L, queueDto.processing());
        assertEquals(2L, queueDto.dead());
        assertEquals(1, queueDto.deadLetters().size());
        MonitoringDto.DeadLetterDto dead = queueDto.deadLetters().get(0);
        assertEquals("dead-1", dead.id());
        assertEquals("leave-accrual", dead.jobName());
        assertEquals("scheduled", dead.trigger());
        assertEquals("t1", dead.tenantId());
        assertEquals(3, dead.attempts());
        assertEquals(deadEnqueued, dead.enqueuedAt());

        MonitoringDto.WorkerRunDto worker = monitoring.lastWorkerRun();
        assertNotNull(worker);
        assertEquals("daily-ops", worker.jobName());
        assertTrue(worker.success());
        assertEquals("1 handler(s)", worker.message());
        assertEquals(daily.finishedAt(), worker.finishedAt());
        assertEquals(workerStarted, worker.startedAt());
        assertEquals("scheduled", worker.trigger());

        MonitoringDto.QueuedRunDto queued = monitoring.lastQueuedRun();
        assertNotNull(queued);
        assertEquals("leave-accrual", queued.jobName());
        assertEquals("manual", queued.trigger());
        assertEquals("t1", queued.tenantId());
        assertFalse(queued.success());
        assertEquals("boom", queued.message());
        assertEquals(queuedFinished, queued.finishedAt());

        ObjectMapper mapper = JsonMapper.builder().findAndAddModules().build();
        JsonNode json = mapper.readTree(mapper.writeValueAsString(monitoring));
        assertTrue(json.has("queue"));
        assertEquals(4, json.get("queue").get("pending").asInt());
        assertEquals(1, json.get("queue").get("processing").asInt());
        assertEquals(2, json.get("queue").get("dead").asInt());
        assertEquals("dead-1", json.get("queue").get("deadLetters").get(0).get("id").asText());
        assertEquals("leave-accrual",
                json.get("queue").get("deadLetters").get(0).get("jobName").asText());
        assertEquals("daily-ops", json.get("lastWorkerRun").get("jobName").asText());
        assertEquals("leave-accrual", json.get("lastQueuedRun").get("jobName").asText());
    }

    @Test
    void monitoringQueueTelemetryIsUnavailableWithoutBeansOrOnFailure() {
        MonitoringServiceImpl bare = bareMonitoringService();
        MonitoringDto noBeans = bare.getMonitoring();

        assertFalse(noBeans.queue().available());
        assertEquals(0L, noBeans.queue().pending());
        assertEquals(0L, noBeans.queue().processing());
        assertEquals(0L, noBeans.queue().dead());
        assertTrue(noBeans.queue().deadLetters().isEmpty());
        assertNull(noBeans.lastWorkerRun());
        assertNull(noBeans.lastQueuedRun());

        JobQueueExecution execution = mock(JobQueueExecution.class);
        JobQueuePort queue = mock(JobQueuePort.class);
        when(execution.queue()).thenReturn(queue);
        when(queue.depths()).thenThrow(new IllegalStateException("redis down"));
        when(execution.getLastRun()).thenThrow(new IllegalStateException("queue state failed"));
        WorkerScheduler scheduler = mock(WorkerScheduler.class);
        when(scheduler.getLastRun()).thenThrow(new IllegalStateException("scheduler failed"));
        bare.setJobQueueExecution(execution);
        bare.setWorkerScheduler(scheduler);

        MonitoringDto failed = bare.getMonitoring();

        assertFalse(failed.queue().available());
        assertEquals(0L, failed.queue().pending());
        assertEquals(0L, failed.queue().processing());
        assertEquals(0L, failed.queue().dead());
        assertTrue(failed.queue().deadLetters().isEmpty());
        assertNull(failed.lastWorkerRun());
        assertNull(failed.lastQueuedRun());
    }
}
