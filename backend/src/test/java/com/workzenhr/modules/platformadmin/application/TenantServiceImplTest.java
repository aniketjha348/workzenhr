package com.workzenhr.modules.platformadmin.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.auth.application.PasswordHasher;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.SessionRepository;
import com.workzenhr.modules.auth.infrastructure.TenantRoleRepository;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.platformadmin.domain.Tenant;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformAuditLogRepository;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformSettingRepository;
import com.workzenhr.modules.platformadmin.infrastructure.TenantRepository;
import com.workzenhr.platform.tenant.TenantEntitlementPort;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import com.workzenhr.platform.tenant.MailPort;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

class TenantServiceImplTest {

    private TenantRepository tenantRepository;
    private PlatformAuditLogRepository auditRepository;
    private TenantUserRepository tenantUserRepository;
    private TenantRoleRepository tenantRoleRepository;
    private SessionRepository sessionRepository;
    private PasswordHasher passwordHasher;
    private PlatformSettingRepository settingRepository;
    private TenantServiceImpl service;

    private static final PlatformActorContextDto OPERATOR =
            new PlatformActorContextDto("op-1", "op@workzenhr.example", "OPERATIONS");
    private static final PlatformActorContextDto SUPER_ADMIN =
            new PlatformActorContextDto("sa-1", "sa@workzenhr.example", "SUPER_ADMIN");

    @BeforeEach
    void setUp() {
        tenantRepository = mock(TenantRepository.class);
        auditRepository = mock(PlatformAuditLogRepository.class);
        tenantUserRepository = mock(TenantUserRepository.class);
        tenantRoleRepository = mock(TenantRoleRepository.class);
        sessionRepository = mock(SessionRepository.class);
        passwordHasher = mock(PasswordHasher.class);
        settingRepository = mock(PlatformSettingRepository.class);
        service = new TenantServiceImpl(tenantRepository, auditRepository, tenantUserRepository,
                tenantRoleRepository, sessionRepository, passwordHasher, settingRepository);
    }

    private static Tenant tenant(String id, String status) {
        Tenant tenant = new Tenant();
        tenant.setId(id);
        tenant.setName("Acme " + id);
        tenant.setSlug("acme-" + id);
        tenant.setStatus(status);
        tenant.setOwnerName("Owner " + id);
        tenant.setOwnerEmail("owner" + id + "@example.com");
        tenant.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        if ("DELETED".equals(status)) {
            tenant.setDeletedAt(Instant.parse("2026-02-01T00:00:00Z"));
        }
        if ("SUSPENDED".equals(status)) {
            tenant.setSuspendedAt(Instant.parse("2026-02-01T00:00:00Z"));
        }
        return tenant;
    }

    private void stubSave() {
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void createWithDuplicateSlugIsRejected() {
        when(tenantRepository.existsBySlugIgnoreCase("acme-co")).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.createTenant(
                OPERATOR,
                new CreateTenantRequestDto("Acme Co", "Acme-Co", "Owner One", "owner@example.com", "starter", null),
                "203.0.113.7"));

        assertEquals(409, ex.status());
        assertEquals("CONFLICT", ex.errorCode());
        verify(tenantRepository, never()).save(any());
    }

    @Test
    void createPersistsBasicActiveTenantAndLowersSlugAndEmail() {
        stubSave();

        CreateTenantResponseDto response = service.createTenant(
                OPERATOR,
                new CreateTenantRequestDto(" Acme Co ", "Acme-Co", " Owner One ", "Owner@Example.COM",
                        "starter", "Software"),
                "203.0.113.7");

        ArgumentCaptor<Tenant> captor = ArgumentCaptor.forClass(Tenant.class);
        verify(tenantRepository).save(captor.capture());
        Tenant saved = captor.getValue();
        assertEquals("acme-co", saved.getSlug());
        assertEquals("owner@example.com", saved.getOwnerEmail());
        assertEquals("ACTIVE", saved.getStatus());
        assertEquals("Acme Co", saved.getName());
        assertEquals("ACTIVE", response.tenant().status());
        // Legacy ctor (no ports): no owner login minted, tempPassword honestly null.
        assertNull(response.tempPassword());
    }

    @Test
    void createTenantEmailsTheOwnerInvitation() {
        stubSaveWithId();
        MailPort mail = mock(MailPort.class);
        when(mail.send(any(MailPort.MailRequest.class))).thenReturn(MailPort.MailResult.sent());
        when(tenantUserRepository.findByTenantIdAndEmailAndDeletedAtIsNull(any(), any()))
                .thenReturn(Optional.empty());
        TenantServiceImpl withPorts = new TenantServiceImpl(tenantRepository, auditRepository,
                tenantUserRepository, tenantRoleRepository, sessionRepository, passwordHasher,
                settingRepository, mock(TenantEntitlementPort.class), null);
        withPorts.setMailPort(mail);
        withPorts.setTenantSuffix("workzenhr.in");

        CreateTenantResponseDto response = withPorts.createTenant(OPERATOR,
                new CreateTenantRequestDto("Acme Co", "acme-co", "Owner One", "owner@example.com",
                        "starter", null),
                "203.0.113.7");

        assertNotNull(response.tempPassword());
        ArgumentCaptor<MailPort.MailRequest> sent = ArgumentCaptor.forClass(MailPort.MailRequest.class);
        verify(mail).send(sent.capture());
        assertEquals("owner@example.com", sent.getValue().to());
        assertEquals(MailPort.INVITATION, sent.getValue().category());
        assertTrue(sent.getValue().textBody().contains("https://acme-co.workzenhr.in/login"));
        assertTrue(sent.getValue().textBody().contains(response.tempPassword()));
    }

    @Test
    void failedOwnerInvitationMailDoesNotFailCreation() {
        stubSaveWithId();
        MailPort mail = mock(MailPort.class);
        when(mail.send(any(MailPort.MailRequest.class)))
                .thenThrow(new IllegalStateException("smtp down"));
        when(tenantUserRepository.findByTenantIdAndEmailAndDeletedAtIsNull(any(), any()))
                .thenReturn(Optional.empty());
        TenantServiceImpl withPorts = new TenantServiceImpl(tenantRepository, auditRepository,
                tenantUserRepository, tenantRoleRepository, sessionRepository, passwordHasher,
                settingRepository, mock(TenantEntitlementPort.class), null);
        withPorts.setMailPort(mail);

        CreateTenantResponseDto response = withPorts.createTenant(OPERATOR,
                new CreateTenantRequestDto("Acme Co", "acme-co", "Owner One", "owner@example.com",
                        "starter", null),
                "203.0.113.7");

        // Mail is best-effort; the operator still gets the one-time password.
        assertNotNull(response.tempPassword());
    }

    private void stubSaveWithId() {
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(inv -> {
            Tenant tenant = inv.getArgument(0);
            tenant.setId("t-new");
            return tenant;
        });
    }

    @Test
    void suspendActiveTenantTransitionsAndStampsSuspension() {
        Tenant tenant = tenant("t1", "ACTIVE");
        when(tenantRepository.findById("t1")).thenReturn(Optional.of(tenant));
        stubSave();

        TenantResponseDto response = service.suspendTenant(OPERATOR, "t1", "203.0.113.7");

        assertEquals("SUSPENDED", response.tenant().status());
        assertNotNull(response.tenant().suspendedAt());
    }

    @Test
    void suspendAlreadySuspendedTenantIsRejected() {
        when(tenantRepository.findById("t1")).thenReturn(Optional.of(tenant("t1", "SUSPENDED")));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.suspendTenant(OPERATOR, "t1", null));

        assertEquals(409, ex.status());
        verify(tenantRepository, never()).save(any());
    }

    @Test
    void activateSuspendedTenantReactivates() {
        Tenant tenant = tenant("t1", "SUSPENDED");
        when(tenantRepository.findById("t1")).thenReturn(Optional.of(tenant));
        stubSave();

        TenantResponseDto response = service.activateTenant(OPERATOR, "t1", null);

        assertEquals("ACTIVE", response.tenant().status());
        assertNull(response.tenant().suspendedAt());
    }

    @Test
    void activateActiveTenantIsRejected() {
        when(tenantRepository.findById("t1")).thenReturn(Optional.of(tenant("t1", "ACTIVE")));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.activateTenant(OPERATOR, "t1", null));

        assertEquals(409, ex.status());
        verify(tenantRepository, never()).save(any());
    }

    @Test
    void deleteSoftDeletesAndRestoreReactivates() {
        Tenant tenant = tenant("t1", "ACTIVE");
        when(tenantRepository.findById("t1")).thenReturn(Optional.of(tenant));
        stubSave();

        TenantResponseDto deleted = service.deleteTenant(SUPER_ADMIN, "t1", null);
        assertEquals("DELETED", deleted.tenant().status());
        assertNotNull(deleted.tenant().deletedAt());

        TenantResponseDto restored = service.restoreTenant(SUPER_ADMIN, "t1", null);
        assertEquals("ACTIVE", restored.tenant().status());
        assertNull(restored.tenant().deletedAt());
        assertNull(restored.tenant().suspendedAt());
    }

    @Test
    void updateDeletedTenantIsRejected() {
        when(tenantRepository.findById("t1")).thenReturn(Optional.of(tenant("t1", "DELETED")));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.updateTenant(
                OPERATOR, "t1", new UpdateTenantRequestDto("New Name", null, null, null, null, null, null), null));

        assertEquals(409, ex.status());
        verify(tenantRepository, never()).save(any());
    }

    @Test
    void listDefaultsToExcludingDeletedWithSearchPattern() {
        Tenant tenant = tenant("t1", "ACTIVE");
        when(tenantRepository.findByStatusNotAndSearchPattern(eq("DELETED"), eq("%acme%"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(tenant)));

        ListResponseDto<TenantDto> response = service.listTenants(
                new TenantListQueryDto(" acme ", null, null, 1, 15));

        assertEquals(1, response.rows().size());
        assertEquals(1, response.total());
        assertEquals("t1", response.rows().get(0).id());
    }

    @Test
    void resetTenantAdminOwnerRequiresSuperAdmin() {
        when(tenantRepository.findById("t1")).thenReturn(Optional.of(tenant("t1", "ACTIVE")));
        TenantUser owner = new TenantUser();
        owner.setId("u1");
        owner.setTenantId("t1");
        owner.setEmail("owner@example.com");
        owner.setRole("OWNER");
        owner.setStatus("ACTIVE");
        when(tenantUserRepository.findById("u1")).thenReturn(Optional.of(owner));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.resetTenantAdmin(
                OPERATOR, "t1", new ResetTenantAdminRequestDto("u1"), null));

        assertEquals(403, ex.status());
        assertEquals("FORBIDDEN", ex.errorCode());
        verify(tenantUserRepository, never()).save(any());
    }

    @Test
    void resetTenantAdminHashesTempPasswordAndForcesChange() {
        when(tenantRepository.findById("t1")).thenReturn(Optional.of(tenant("t1", "ACTIVE")));
        TenantUser user = new TenantUser();
        user.setId("u1");
        user.setTenantId("t1");
        user.setEmail("hr@example.com");
        user.setRole("HR_ADMIN");
        user.setStatus("INVITED");
        when(tenantUserRepository.findById("u1")).thenReturn(Optional.of(user));
        when(passwordHasher.hash(any(String.class))).thenReturn("$2a$12$storedhashvalue");

        TempPasswordDto response = service.resetTenantAdmin(
                OPERATOR, "t1", new ResetTenantAdminRequestDto("u1"), null);

        ArgumentCaptor<TenantUser> captor = ArgumentCaptor.forClass(TenantUser.class);
        verify(tenantUserRepository).save(captor.capture());
        assertEquals("$2a$12$storedhashvalue", captor.getValue().getPasswordHash());
        assertEquals(Boolean.TRUE, captor.getValue().getMustChangePassword());
        assertEquals("ACTIVE", captor.getValue().getStatus());
        assertNotNull(response.tempPassword());
    }


    @Test
    void createWithPortsProvisionsTrialAndMintsOwner() {
        TenantEntitlementPort entitlement = mock(TenantEntitlementPort.class);
        EmployeeDirectoryPort directory = mock(EmployeeDirectoryPort.class);
        TenantServiceImpl full = new TenantServiceImpl(tenantRepository, auditRepository, tenantUserRepository,
                tenantRoleRepository, sessionRepository, passwordHasher, settingRepository, entitlement, directory);
        Tenant savedTenant = tenant("new1", "ACTIVE");
        when(tenantRepository.findBySlugIgnoreCase("acme-co")).thenReturn(Optional.empty());
        when(tenantRepository.findBySlug("acme-co")).thenReturn(Optional.empty());
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(inv -> {
            Tenant v = inv.getArgument(0); v.setId("t-new"); return v;
        });
        when(entitlement.provisionTrial(eq("t-new"), eq("starter"), any())).thenReturn(Optional.empty());
        when(entitlement.seatLimit("t-new")).thenReturn(Optional.empty());
        when(tenantUserRepository.findByTenantIdAndEmailAndDeletedAtIsNull("t-new", "owner@example.com"))
                .thenReturn(Optional.empty());
        when(passwordHasher.hash(any(String.class))).thenReturn("$2a$12$storedhashvalue");
        when(tenantUserRepository.save(any(TenantUser.class))).thenAnswer(inv -> inv.getArgument(0));

        CreateTenantResponseDto response = full.createTenant(OPERATOR,
                new CreateTenantRequestDto("Acme Co", "Acme-Co", "Owner One", "Owner@Example.COM", "starter", null),
                "203.0.113.7");

        org.junit.jupiter.api.Assertions.assertNotNull(response.tempPassword());
        ArgumentCaptor<TenantUser> cap = ArgumentCaptor.forClass(TenantUser.class);
        verify(tenantUserRepository).save(cap.capture());
        assertEquals("OWNER", cap.getValue().getRole());
        assertEquals("t-new", cap.getValue().getTenantId());
        assertEquals(java.lang.Boolean.TRUE, cap.getValue().getMustChangePassword());
        verify(entitlement).provisionTrial(eq("t-new"), eq("starter"), any());
    }

    @Test
    void createReplaySameOwnerAndPlanReturnsExistingWithoutReminting() {
        TenantEntitlementPort entitlement = mock(TenantEntitlementPort.class);
        TenantServiceImpl full = new TenantServiceImpl(tenantRepository, auditRepository, tenantUserRepository,
                tenantRoleRepository, sessionRepository, passwordHasher, settingRepository, entitlement, mock(EmployeeDirectoryPort.class));
        Tenant existing = tenant("t1", "ACTIVE");
        existing.setSlug("acme-co");
        existing.setOwnerEmail("owner@example.com");
        when(tenantRepository.findBySlugIgnoreCase("acme-co")).thenReturn(Optional.of(existing));
        when(entitlement.findByTenantId("t1")).thenReturn(Optional.of(new TenantEntitlementPort.Entitlement(
                "s1", "p1", "Starter", "starter", "TRIAL", "MONTHLY", 10, null, null, null, null)));

        CreateTenantResponseDto response = full.createTenant(OPERATOR,
                new CreateTenantRequestDto("Acme Co", "Acme-Co", "Owner One", "owner@example.com", "starter", null), "203.0.113.7");

        assertEquals("t1", response.tenant().id());
        assertNull(response.tempPassword());
        verify(tenantRepository, never()).save(any());
    }

    @Test
    void getTenantDetailWithPortsProjectsEmployeeNamesCountsAndSubscription() {
        TenantEntitlementPort entitlement = mock(TenantEntitlementPort.class);
        EmployeeDirectoryPort directory = mock(EmployeeDirectoryPort.class);
        TenantServiceImpl full = new TenantServiceImpl(tenantRepository, auditRepository, tenantUserRepository,
                tenantRoleRepository, sessionRepository, passwordHasher, settingRepository, entitlement, directory);
        when(tenantRepository.findById("t1")).thenReturn(Optional.of(tenant("t1", "ACTIVE")));
        TenantUser user = new TenantUser();
        user.setId("u1");
        user.setTenantId("t1");
        user.setEmail("hr@example.com");
        user.setRole("HR_ADMIN");
        user.setStatus("ACTIVE");
        user.setEmployeeId("emp-1");
        when(tenantUserRepository.findByTenantIdAndDeletedAtIsNullOrderByCreatedAtAsc("t1"))
                .thenReturn(List.of(user));
        when(directory.summariesById("t1", List.of("emp-1")))
                .thenReturn(Map.of("emp-1", new EmployeeDirectoryPort.EmployeeSummary("emp-1", "Priya Sharma", "E-1")));
        when(directory.countActiveEmployees("t1")).thenReturn(42L);
        when(auditRepository.findAllByEntityTypeAndEntityIdOrderByCreatedAtDesc("TENANT", "t1"))
                .thenReturn(List.of());
        when(entitlement.findByTenantId("t1")).thenReturn(Optional.of(new TenantEntitlementPort.Entitlement(
                "s1", "p1", "Starter", "starter", "TRIAL", "MONTHLY", 10,
                Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2026-01-15T00:00:00Z"), null, null)));

        TenantDetailDto detail = full.getTenantDetail("t1");

        assertEquals("t1", detail.tenant().id());
        assertEquals("Priya Sharma", detail.users().rows().get(0).employeeName());
        assertEquals(42L, detail.stats().employees());
        assertEquals(1L, detail.stats().users());
        assertEquals("starter", detail.subscription().planKey());
        assertEquals(0, detail.payments().size());
    }

    @Test
    void getTenantDetailWithoutPortsStaysHonestlyEmpty() {
        when(tenantRepository.findById("t1")).thenReturn(Optional.of(tenant("t1", "ACTIVE")));
        when(tenantUserRepository.findByTenantIdAndDeletedAtIsNullOrderByCreatedAtAsc("t1"))
                .thenReturn(List.of());
        when(auditRepository.findAllByEntityTypeAndEntityIdOrderByCreatedAtDesc("TENANT", "t1"))
                .thenReturn(List.of());

        TenantDetailDto detail = service.getTenantDetail("t1");

        assertNull(detail.subscription());
        assertEquals(0L, detail.stats().employees());
        assertEquals(0L, detail.stats().users());
        assertNull(detail.stats().lastActivityAt());
        assertEquals(0, detail.payments().size());
    }

    @Test
    void createWithSeatLimitReachedRejectsBeforeMintingOwner() {
        TenantEntitlementPort entitlement = mock(TenantEntitlementPort.class);
        TenantServiceImpl full = new TenantServiceImpl(tenantRepository, auditRepository, tenantUserRepository,
                tenantRoleRepository, sessionRepository, passwordHasher, settingRepository, entitlement,
                mock(EmployeeDirectoryPort.class));
        when(tenantRepository.findBySlugIgnoreCase("acme-co")).thenReturn(Optional.empty());
        when(tenantRepository.findBySlug("acme-co")).thenReturn(Optional.empty());
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(inv -> {
            Tenant v = inv.getArgument(0); v.setId("t-new"); return v;
        });
        when(entitlement.provisionTrial(eq("t-new"), eq("starter"), any())).thenReturn(Optional.empty());
        when(entitlement.seatLimit("t-new")).thenReturn(Optional.of(1));
        when(tenantUserRepository.findByTenantIdAndEmailAndDeletedAtIsNull("t-new", "owner@example.com"))
                .thenReturn(Optional.empty());
        when(tenantUserRepository.countByTenantIdAndDeletedAtIsNull("t-new")).thenReturn(1L);

        BusinessException ex = assertThrows(BusinessException.class, () -> full.createTenant(OPERATOR,
                new CreateTenantRequestDto("Acme Co", "Acme-Co", "Owner One", "Owner@Example.COM", "starter", null),
                "203.0.113.7"));

        assertEquals(400, ex.status());
        assertEquals("VALIDATION_FAILED", ex.errorCode());
        verify(entitlement).provisionTrial(eq("t-new"), eq("starter"), any());
        verify(tenantUserRepository, never()).save(any());
        verify(passwordHasher, never()).hash(any(String.class));
    }

    // ------------------------------------------- feature overrides (SEC-02)

    @Test
    void updateFeatureOverridesPersistsSortedJsonAndAudits() {
        stubSave();
        Tenant tenant = tenant("t-1", "ACTIVE");
        when(tenantRepository.findById("t-1")).thenReturn(Optional.of(tenant));

        TenantFeatureOverridesDto result = service.updateTenantFeatureOverrides(
                OPERATOR, "t-1",
                new UpdateTenantFeatureOverridesRequestDto(Map.of("payroll", false, "attendance", true)),
                "203.0.113.7");

        assertEquals(Map.of("attendance", true, "payroll", false), result.features());
        assertEquals("{\"attendance\":true,\"payroll\":false}", tenant.getFeatureOverrides());
        verify(tenantRepository).save(tenant);
        verify(auditRepository).save(any());
    }

    @Test
    void updateFeatureOverridesEmptyMapClearsStoredOverrides() {
        stubSave();
        Tenant tenant = tenant("t-1", "ACTIVE");
        tenant.setFeatureOverrides("{\"attendance\":false}");
        when(tenantRepository.findById("t-1")).thenReturn(Optional.of(tenant));

        TenantFeatureOverridesDto result = service.updateTenantFeatureOverrides(
                OPERATOR, "t-1", new UpdateTenantFeatureOverridesRequestDto(Map.of()), "ip");

        assertEquals(Map.of(), result.features());
        org.junit.jupiter.api.Assertions.assertNull(tenant.getFeatureOverrides());
    }

    @Test
    void updateFeatureOverridesRejectsInvalidKeysNullValuesAndOversizeMaps() {
        Tenant tenant = tenant("t-1", "ACTIVE");
        when(tenantRepository.findById("t-1")).thenReturn(Optional.of(tenant));

        BusinessException badKey = assertThrows(BusinessException.class, () ->
                service.updateTenantFeatureOverrides(OPERATOR, "t-1",
                        new UpdateTenantFeatureOverridesRequestDto(Map.of("Bad Key", true)), "ip"));
        assertEquals(400, badKey.status());
        assertEquals("VALIDATION_FAILED", badKey.errorCode());

        Map<String, Boolean> nullValue = new java.util.LinkedHashMap<>();
        nullValue.put("attendance", null);
        BusinessException nullEntry = assertThrows(BusinessException.class, () ->
                service.updateTenantFeatureOverrides(OPERATOR, "t-1",
                        new UpdateTenantFeatureOverridesRequestDto(nullValue), "ip"));
        assertEquals(400, nullEntry.status());

        Map<String, Boolean> tooMany = new java.util.LinkedHashMap<>();
        for (int i = 0; i < 51; i++) {
            tooMany.put("flag_" + i, true);
        }
        BusinessException oversize = assertThrows(BusinessException.class, () ->
                service.updateTenantFeatureOverrides(OPERATOR, "t-1",
                        new UpdateTenantFeatureOverridesRequestDto(tooMany), "ip"));
        assertEquals(400, oversize.status());

        verify(tenantRepository, never()).save(any());
    }

    @Test
    void updateFeatureOverridesRejectsDeletedTenant() {
        Tenant tenant = tenant("t-1", "DELETED");
        when(tenantRepository.findById("t-1")).thenReturn(Optional.of(tenant));

        BusinessException ex = assertThrows(BusinessException.class, () ->
                service.updateTenantFeatureOverrides(OPERATOR, "t-1",
                        new UpdateTenantFeatureOverridesRequestDto(Map.of("attendance", false)), "ip"));

        assertEquals(409, ex.status());
        verify(tenantRepository, never()).save(any());
    }

    @Test
    void getFeatureOverridesParsesStoredJsonAnd404sUnknownTenant() {
        Tenant tenant = tenant("t-1", "ACTIVE");
        tenant.setFeatureOverrides("{\"documents\":false}");
        when(tenantRepository.findById("t-1")).thenReturn(Optional.of(tenant));
        when(tenantRepository.findById("missing")).thenReturn(Optional.empty());

        assertEquals(Map.of("documents", false),
                service.getTenantFeatureOverrides("t-1").features());
        assertEquals(404, assertThrows(BusinessException.class,
                () -> service.getTenantFeatureOverrides("missing")).status());
    }

}
