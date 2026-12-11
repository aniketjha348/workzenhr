package com.workzenhr.modules.platformadmin.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.auth.domain.Session;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.SessionRepository;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.platformadmin.domain.DemoRequest;
import com.workzenhr.modules.platformadmin.domain.PlatformAuditLog;
import com.workzenhr.modules.platformadmin.domain.Tenant;
import com.workzenhr.modules.platformadmin.infrastructure.DemoRequestRepository;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformAuditLogRepository;
import com.workzenhr.modules.platformadmin.infrastructure.TenantRepository;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

class PlatformAdminReadServicesTest {

    private static final PlatformActorContextDto OPERATOR =
            new PlatformActorContextDto("op-1", "op@workzenhr.example", "OPERATIONS");

    private static Tenant tenant(String id, String status) {
        Tenant tenant = new Tenant();
        tenant.setId(id);
        tenant.setName("Tenant " + id);
        tenant.setSlug("tenant-" + id);
        tenant.setStatus(status);
        tenant.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        return tenant;
    }

    private static DemoRequest demo(String id, String status) {
        DemoRequest demo = new DemoRequest();
        demo.setId(id);
        demo.setName("Lead " + id);
        demo.setEmail("lead@example.com");
        demo.setCompany("Acme");
        demo.setStatus(status);
        demo.setCreatedAt(Instant.parse("2026-12-01T00:00:00Z"));
        return demo;
    }

    private static Session session(LocalDateTime expiresAt, LocalDateTime revokedAt) {
        Session session = new Session();
        session.setUserType("TENANT");
        session.setUserId("u1");
        session.setTenantId("t1");
        session.setExpiresAt(expiresAt);
        session.setRevokedAt(revokedAt);
        return session;
    }

    @Test
    void monitoringUsesJvmUptimeAndRepositoryCounts() {
        TenantRepository tenantRepository = mock(TenantRepository.class);
        TenantUserRepository tenantUserRepository = mock(TenantUserRepository.class);
        DemoRequestRepository demoRepository = mock(DemoRequestRepository.class);
        SessionRepository sessionRepository = mock(SessionRepository.class);

        when(tenantRepository.countByStatusNot("DELETED")).thenReturn(2L);
        when(tenantRepository.findAllByStatusNotOrderByCreatedAtAsc("DELETED"))
                .thenReturn(List.of(tenant("t1", "ACTIVE"), tenant("t2", "SUSPENDED")));
        TenantUser u1 = new TenantUser();
        u1.setId("u1");
        u1.setTenantId("t1");
        TenantUser u2 = new TenantUser();
        u2.setId("u2");
        u2.setTenantId("t1");
        when(tenantUserRepository.findByTenantIdAndDeletedAtIsNullOrderByCreatedAtAsc("t1"))
                .thenReturn(List.of(u1, u2));
        when(tenantUserRepository.findByTenantIdAndDeletedAtIsNullOrderByCreatedAtAsc("t2"))
                .thenReturn(List.of());

        LocalDateTime now = LocalDateTime.now();
        when(sessionRepository.findAll()).thenReturn(List.of(
                session(now.plusDays(1), null),
                session(now.plusDays(1), null),
                session(now.plusDays(1), now.minusMinutes(5)),
                session(now.minusDays(1), null)));
        when(demoRepository.findTop50ByOrderByCreatedAtDesc()).thenReturn(List.of(demo("d1", "NEW")));

        MonitoringServiceImpl service = new MonitoringServiceImpl(
                tenantRepository, tenantUserRepository, demoRepository, sessionRepository);
        MonitoringDto response = service.getMonitoring();

        assertTrue(response.health().uptimeSeconds() >= 0, "JVM uptime must be real (non-negative)");
        assertEquals(2, response.health().tenantCount());
        assertEquals(2, response.health().activeSessions(), "only unrevoked unexpired sessions count");
        assertEquals(0, response.health().dbSizeBytes(), "pg_database_size deferred, never heap mislabeled");
        assertEquals(0, response.health().employeeCount());
        assertEquals(2, response.tenantUsage().size());
        assertEquals(2, response.tenantUsage().get(0).users());
        assertEquals(0, response.tenantUsage().get(0).employees());
        assertTrue(response.recentErrors().isEmpty());
        assertEquals(1, response.demoRequests().size());
    }

    @Test
    void auditListAppliesSearchAndActorPatternsPaged() {
        PlatformAuditLogRepository auditRepository = mock(PlatformAuditLogRepository.class);
        PlatformAuditLog log = new PlatformAuditLog();
        log.setId("a1");
        log.setActorEmail("op@workzenhr.example");
        log.setAction("tenant.suspended");
        log.setEntityType("TENANT");
        log.setEntityId("t1");
        log.setSummary("Workspace suspended.");
        log.setCreatedAt(Instant.parse("2026-12-01T00:00:00Z"));
        when(auditRepository.findBySearchAndActorPattern(eq("%suspend%"), eq("%"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(log)));

        PlatformAuditLogServiceImpl service = new PlatformAuditLogServiceImpl(auditRepository);
        ListResponseDto<AuditLogDto> response = service.listPlatformAuditLogs(
                new PlatformAuditLogListQueryDto(" suspend ", null, 1, 15));

        assertEquals(1, response.rows().size());
        assertEquals(1, response.total());
        assertEquals(1, response.page());
        assertEquals(15, response.pageSize());
        assertEquals("tenant.suspended", response.rows().get(0).action());
        assertNull(response.rows().get(0).actorRole());
    }

    @Test
    void demoUpdateChangesStatusAndWrites() {
        DemoRequestRepository demoRepository = mock(DemoRequestRepository.class);
        PlatformAuditLogRepository auditRepository = mock(PlatformAuditLogRepository.class);
        DemoRequest existing = demo("d1", "NEW");
        when(demoRepository.findById("d1")).thenReturn(Optional.of(existing));
        when(demoRepository.save(any(DemoRequest.class))).thenAnswer(inv -> inv.getArgument(0));

        DemoRequestServiceImpl service = new DemoRequestServiceImpl(demoRepository, auditRepository);
        DemoRequestResponseDto response = service.updateDemoRequest(
                OPERATOR, "d1", new DemoRequestPatchDto("CONTACTED", null), "203.0.113.7");

        assertEquals("CONTACTED", response.demoRequest().status());
        verify(demoRepository).save(existing);
    }

    @Test
    void demoNoOpPatchSkipsWrite() {
        DemoRequestRepository demoRepository = mock(DemoRequestRepository.class);
        PlatformAuditLogRepository auditRepository = mock(PlatformAuditLogRepository.class);
        when(demoRepository.findById("d1")).thenReturn(Optional.of(demo("d1", "NEW")));

        DemoRequestServiceImpl service = new DemoRequestServiceImpl(demoRepository, auditRepository);
        DemoRequestResponseDto response = service.updateDemoRequest(
                OPERATOR, "d1", new DemoRequestPatchDto("NEW", false), null);

        assertEquals("NEW", response.demoRequest().status());
        verify(demoRepository, never()).save(any());
    }

    @Test
    void demoUpdateInvalidStatusRejected() {
        DemoRequestRepository demoRepository = mock(DemoRequestRepository.class);
        PlatformAuditLogRepository auditRepository = mock(PlatformAuditLogRepository.class);
        when(demoRepository.findById("d1")).thenReturn(Optional.of(demo("d1", "NEW")));

        DemoRequestServiceImpl service = new DemoRequestServiceImpl(demoRepository, auditRepository);
        BusinessException ex = assertThrows(BusinessException.class, () -> service.updateDemoRequest(
                OPERATOR, "d1", new DemoRequestPatchDto("BOGUS", null), null));

        assertEquals(400, ex.status());
        verify(demoRepository, never()).save(any());
    }

    @Test
    void demoSubmitLowercasesEmailAndDefaultsNew() {
        DemoRequestRepository demoRepository = mock(DemoRequestRepository.class);
        PlatformAuditLogRepository auditRepository = mock(PlatformAuditLogRepository.class);
        DemoRequestServiceImpl service = new DemoRequestServiceImpl(demoRepository, auditRepository);

        service.submitDemoRequest(new PublicDemoRequestDto(
                "Lead One", "Lead@Example.COM", "Acme", " ", null, null));

        org.mockito.ArgumentCaptor<DemoRequest> captor =
                org.mockito.ArgumentCaptor.forClass(DemoRequest.class);
        verify(demoRepository).save(captor.capture());
        assertEquals("lead@example.com", captor.getValue().getEmail());
        assertEquals("NEW", captor.getValue().getStatus());
        assertNull(captor.getValue().getCompanySize());
    }
}
