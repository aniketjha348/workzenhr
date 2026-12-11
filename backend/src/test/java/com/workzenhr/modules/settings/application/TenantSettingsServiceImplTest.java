package com.workzenhr.modules.settings.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.settings.domain.TenantAuditLog;
import com.workzenhr.modules.settings.domain.TenantStatutoryProfile;
import com.workzenhr.modules.settings.infrastructure.TenantAuditLogRepository;
import com.workzenhr.modules.settings.infrastructure.TenantStatutoryProfileRepository;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;
import com.workzenhr.platform.tenant.TenantOrganizationData;
import com.workzenhr.platform.tenant.TenantOrganizationPort;
import com.workzenhr.platform.tenant.PlatformSettingsData;
import com.workzenhr.platform.tenant.PlatformSettingsPort;
import com.workzenhr.platform.tenant.TenantRegistryPort;
import java.util.Map;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class TenantSettingsServiceImplTest {

    private static final Instant NOW = Instant.parse("2026-12-09T10:15:30Z");

    private TenantRegistryPort tenantRegistry;
    private TenantStatutoryProfileRepository statutoryRepository;
    private TenantAuditLogRepository auditRepository;
    private TenantOrganizationPort organizationPort;
    private TenantSettingsServiceImpl service;

    private static TenantContext registryContext(String tenantId) {
        return new TenantContext(tenantId, "acme", "acme.example.com", ZoneId.of("Asia/Kolkata"), "ACTIVE");
    }

    private static TenantSettingsActorContext actor(String tenantId, List<String> permissions) {
        return new TenantSettingsActorContext(tenantId, "hr@example.com", "HR_ADMIN", permissions);
    }

    private static TenantSettingsActorContext manageActor() {
        return actor("tenant-1", List.of("settings:manage"));
    }

    private static TenantStatutoryProfile statutoryProfile() {
        TenantStatutoryProfile profile = new TenantStatutoryProfile("sp-1", "tenant-1");
        profile.setLegalName("Acme Pvt Ltd");
        profile.setPan("ABCDE1234F");
        profile.setCity("Pune");
        profile.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        profile.setUpdatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        return profile;
    }

    private static SettingsPatchRequest patchWith(StatutoryProfilePatchRequest statutory) {
        // Org fields (name/timezone) are carried; with no org persistence wired
        // (port save returns empty/null in legacy tests) they must not be echoed.
        return new SettingsPatchRequest(
                "Renamed Co", null, null, null, null, null, null, "UTC",
                null, null, null, null, statutory);
    }

    private static TenantOrganizationData organizationData() {
        return new TenantOrganizationData(
                "tenant-1", "tenant-1", "Acme Corp", "acme", "IT", "11-50", "About Acme",
                "AC", "#059669", List.of(0, 6), "Asia/Kolkata", "FINANCIAL", 4, true,
                "03-31", "ACTIVE", Instant.parse("2026-01-01T00:00:00Z"));
    }

    private static StatutoryProfilePatchRequest statutoryPatch() {
        return new StatutoryProfilePatchRequest(
                " Acme Pvt Ltd ", "abcde1234f", null, null, " Pune ", null, null, null,
                null, null, null, null, null, null, null, null);
    }

    @BeforeEach
    void setUp() {
        TenantContextHolder.clear();
        tenantRegistry = mock(TenantRegistryPort.class);
        statutoryRepository = mock(TenantStatutoryProfileRepository.class);
        auditRepository = mock(TenantAuditLogRepository.class);
        organizationPort = mock(TenantOrganizationPort.class);
        // Default: no persisted org profile (registry fallback), org patch not applied.
        when(organizationPort.findById("tenant-1")).thenReturn(Optional.empty());
        when(organizationPort.save(any(TenantOrganizationData.class))).thenReturn(Optional.empty());
        service = new TenantSettingsServiceImpl(
                tenantRegistry, statutoryRepository, auditRepository, organizationPort,
                Clock.fixed(NOW, ZoneId.of("UTC")));
        when(statutoryRepository.save(any(TenantStatutoryProfile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(auditRepository.save(any(TenantAuditLog.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    void getMergesHolderRegistryContextWithStatutoryProfile() {
        TenantContextHolder.set(registryContext("tenant-1"));
        when(statutoryRepository.findByTenantId("tenant-1"))
                .thenReturn(Optional.of(statutoryProfile()));

        TenantSettingsDto response = service.getTenantSettings(manageActor());

        TenantOrganizationDto organization = response.organization();
        assertEquals("tenant-1", organization.id());
        assertEquals("acme", organization.slug());
        assertEquals("Asia/Kolkata", organization.timezone());
        assertEquals("ACTIVE", organization.status());
        // No persisted org profile stubbed: registry fallback leaves them null.
        assertNull(organization.name());
        assertNull(organization.industry());
        assertNull(organization.weeklyOffDays());
        assertNull(organization.createdAt());
        assertEquals("Acme Pvt Ltd", response.statutory().legalName());
        assertEquals("ABCDE1234F", response.statutory().pan());
        assertEquals("Pune", response.statutory().city());
        assertNull(response.statutory().tan());
        assertTrue(response.features().isEmpty());
        assertNull(response.maintenance());
        // Holder context is already registry-resolved: no second registry lookup.
        verifyNoInteractions(tenantRegistry);
    }

    @Test
    void getWithoutManagePermissionHidesStatutoryAndSkipsRepository() {
        TenantContextHolder.set(registryContext("tenant-1"));

        TenantSettingsDto response =
                service.getTenantSettings(actor("tenant-1", List.of("ess:access")));

        assertNull(response.statutory());
        assertEquals("acme", response.organization().slug());
        verify(statutoryRepository, never()).findByTenantId(any());
    }

    @Test
    void getWithWildcardPermissionSeesStatutory() {
        TenantContextHolder.set(registryContext("tenant-1"));
        when(statutoryRepository.findByTenantId("tenant-1"))
                .thenReturn(Optional.of(statutoryProfile()));

        TenantSettingsDto response = service.getTenantSettings(actor("tenant-1", List.of("*")));

        assertEquals("Acme Pvt Ltd", response.statutory().legalName());
    }

    @Test
    void getResolvesViaRegistrySlugWhenNoHolderBound() {
        when(tenantRegistry.findBySlug("tenant-1")).thenReturn(Optional.of(registryContext("tenant-1")));
        when(statutoryRepository.findByTenantId("tenant-1")).thenReturn(Optional.empty());

        TenantSettingsDto response = service.getTenantSettings(manageActor());

        assertEquals("tenant-1", response.organization().id());
        // No statutory row yet: TS statutoryFor shape is an all-null DTO, not null.
        assertNotNull(response.statutory());
        assertNull(response.statutory().legalName());
        verify(tenantRegistry).findBySlug("tenant-1");
    }

    @Test
    void unknownTenantRegistryMissIsNotFound() {
        when(tenantRegistry.findBySlug("missing-tenant")).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getTenantSettings(actor("missing-tenant", List.of("settings:manage"))));

        assertEquals("NOT_FOUND", ex.errorCode());
        assertEquals(404, ex.status());
        verify(statutoryRepository, never()).findByTenantId(any());
    }

    @Test
    void holderTenantMismatchIsForbidden() {
        TenantContextHolder.set(registryContext("tenant-2"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getTenantSettings(manageActor()));

        assertEquals("FORBIDDEN", ex.errorCode());
        assertEquals(403, ex.status());
        verify(statutoryRepository, never()).findByTenantId(any());
        verifyNoInteractions(tenantRegistry);
    }

    @Test
    void missingTenantIdIsValidationFailed() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getTenantSettings(actor(null, List.of())));

        assertEquals("VALIDATION_FAILED", ex.errorCode());
        assertEquals(400, ex.status());
    }

    @Test
    void patchCreatesStatutoryProfileWhenAbsent() {
        when(tenantRegistry.findBySlug("tenant-1")).thenReturn(Optional.of(registryContext("tenant-1")));
        when(statutoryRepository.findByTenantId("tenant-1")).thenReturn(Optional.empty());

        TenantSettingsUpdateDto response =
                service.updateTenantSettings(manageActor(), patchWith(statutoryPatch()));

        ArgumentCaptor<TenantStatutoryProfile> captor = ArgumentCaptor.forClass(TenantStatutoryProfile.class);
        verify(statutoryRepository).save(captor.capture());
        TenantStatutoryProfile saved = captor.getValue();
        assertEquals("tenant-1", saved.getTenantId());
        assertNotNull(saved.getId());
        assertEquals("Acme Pvt Ltd", saved.getLegalName());
        // TS schema transforms applied in the service: PAN upper-cased, strings trimmed.
        assertEquals("ABCDE1234F", saved.getPan());
        assertEquals("Pune", saved.getCity());
        assertNull(saved.getTan());
        assertEquals(NOW, saved.getCreatedAt());
        assertEquals(NOW, saved.getUpdatedAt());

        assertEquals("Acme Pvt Ltd", response.statutory().legalName());
        assertEquals("ABCDE1234F", response.statutory().pan());
        // Org patch not applied (port save empty): response falls back to the
        // registry context, so the patch's name/timezone are NOT echoed.
        assertNull(response.organization().name());
        assertEquals("Asia/Kolkata", response.organization().timezone());
        assertEquals("acme", response.organization().slug());

        ArgumentCaptor<TenantAuditLog> auditCaptor = ArgumentCaptor.forClass(TenantAuditLog.class);
        verify(auditRepository).save(auditCaptor.capture());
        TenantAuditLog audit = auditCaptor.getValue();
        assertEquals("tenant-1", audit.getTenantId());
        assertEquals("hr@example.com", audit.getActorEmail());
        assertEquals("HR_ADMIN", audit.getActorRole());
        assertEquals("settings.updated", audit.getAction());
        assertEquals("TENANT", audit.getEntityType());
        assertEquals("tenant-1", audit.getEntityId());
        assertEquals(NOW, audit.getCreatedAt());
    }

    @Test
    void patchUpdatesOnlyPresentStatutoryFields() {
        TenantStatutoryProfile existing = statutoryProfile();
        when(tenantRegistry.findBySlug("tenant-1")).thenReturn(Optional.of(registryContext("tenant-1")));
        when(statutoryRepository.findByTenantId("tenant-1")).thenReturn(Optional.of(existing));

        StatutoryProfilePatchRequest patch = new StatutoryProfilePatchRequest(
                null, null, null, null, null, "Maharashtra", null, null,
                null, null, null, null, null, null, null, null);
        TenantSettingsUpdateDto response =
                service.updateTenantSettings(manageActor(), patchWith(patch));

        assertEquals("sp-1", existing.getId());
        assertEquals("Acme Pvt Ltd", existing.getLegalName());
        assertEquals("ABCDE1234F", existing.getPan());
        assertEquals("Pune", existing.getCity());
        assertEquals("Maharashtra", existing.getState());
        assertEquals(NOW, existing.getUpdatedAt());
        assertEquals(Instant.parse("2026-01-01T00:00:00Z"), existing.getCreatedAt());
        assertEquals("Maharashtra", response.statutory().state());
        verify(statutoryRepository).save(existing);
    }

    @Test
    void patchWithoutStatutoryLeavesProfileUntouchedAndReturnsCurrent() {
        when(tenantRegistry.findBySlug("tenant-1")).thenReturn(Optional.of(registryContext("tenant-1")));
        when(statutoryRepository.findByTenantId("tenant-1"))
                .thenReturn(Optional.of(statutoryProfile()));

        TenantSettingsUpdateDto response =
                service.updateTenantSettings(manageActor(), patchWith(null));

        verify(statutoryRepository, never()).save(any());
        assertEquals("Acme Pvt Ltd", response.statutory().legalName());
        assertNull(response.organization().name());
    }

    @Test
    void getMapsPersistedOrganizationProfileFromPort() {
        TenantContextHolder.set(registryContext("tenant-1"));
        when(organizationPort.findById("tenant-1")).thenReturn(Optional.of(organizationData()));
        when(statutoryRepository.findByTenantId("tenant-1")).thenReturn(Optional.empty());

        TenantOrganizationDto organization = service.getTenantSettings(manageActor()).organization();

        assertEquals("tenant-1", organization.id());
        assertEquals("Acme Corp", organization.name());
        assertEquals("acme", organization.slug());
        assertEquals("IT", organization.industry());
        assertEquals("11-50", organization.companySize());
        assertEquals("About Acme", organization.about());
        assertEquals("AC", organization.logoText());
        assertEquals("#059669", organization.brandColor());
        assertEquals(List.of(0, 6), organization.weeklyOffDays());
        assertEquals("Asia/Kolkata", organization.timezone());
        assertEquals("FINANCIAL", organization.leaveYearType());
        assertEquals(4, organization.leaveYearStartMonth());
        assertEquals(true, organization.allowCrossYearLeave());
        assertEquals("03-31", organization.taxDeclarationLockDayMonth());
        assertEquals("ACTIVE", organization.status());
        assertEquals(Instant.parse("2026-01-01T00:00:00Z"), organization.createdAt());
    }

    @Test
    void patchPersistsValidatedOrganizationFieldsAndEchoesSaved() {
        when(tenantRegistry.findBySlug("tenant-1")).thenReturn(Optional.of(registryContext("tenant-1")));
        when(statutoryRepository.findByTenantId("tenant-1")).thenReturn(Optional.empty());
        TenantOrganizationData saved = organizationData();
        when(organizationPort.save(any(TenantOrganizationData.class))).thenReturn(Optional.of(saved));
        // Patch: untrimmed name, unsorted/duplicated weeklyOffDays, lowercase leaveYearType.
        SettingsPatchRequest patch = new SettingsPatchRequest(
                " Acme Corp ", null, null, null, "AC", null, List.of(6, 0, 6), null,
                "03-31", "financial", 4, null, null);

        TenantSettingsUpdateDto response = service.updateTenantSettings(manageActor(), patch);

        ArgumentCaptor<TenantOrganizationData> captor = ArgumentCaptor.forClass(TenantOrganizationData.class);
        verify(organizationPort).save(captor.capture());
        TenantOrganizationData payload = captor.getValue();
        assertEquals("tenant-1", payload.tenantId());
        assertEquals("Acme Corp", payload.name());
        assertEquals(List.of(0, 6), payload.weeklyOffDays());
        assertEquals("FINANCIAL", payload.leaveYearType());
        assertEquals(4, payload.leaveYearStartMonth());
        assertEquals("03-31", payload.taxDeclarationLockDayMonth());
        // Response echoes the persisted row, not the raw patch.
        assertEquals("Acme Corp", response.organization().name());
        assertEquals(List.of(0, 6), response.organization().weeklyOffDays());
        assertEquals("FINANCIAL", response.organization().leaveYearType());
        ArgumentCaptor<TenantAuditLog> auditCaptor = ArgumentCaptor.forClass(TenantAuditLog.class);
        verify(auditRepository).save(auditCaptor.capture());
        assertEquals("Updated organization profile (organization).", auditCaptor.getValue().getSummary());
    }

    @Test
    void patchInvalidOrganizationFieldFailsBeforeAnyWrite() {
        when(tenantRegistry.findBySlug("tenant-1")).thenReturn(Optional.of(registryContext("tenant-1")));
        SettingsPatchRequest patch = new SettingsPatchRequest(
                null, null, null, null, null, "red", List.of(7), null,
                null, null, null, null, statutoryPatch());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.updateTenantSettings(manageActor(), patch));

        assertEquals("VALIDATION_FAILED", ex.errorCode());
        assertEquals(400, ex.status());
        verify(organizationPort, never()).save(any());
        verify(statutoryRepository, never()).save(any());
        verify(auditRepository, never()).save(any());
    }

    // -- Wave X: platform settings port slices --------------------------------

    private TenantSettingsServiceImpl serviceWithPlatformPort(PlatformSettingsPort port) {
        return new TenantSettingsServiceImpl(
                tenantRegistry, statutoryRepository, auditRepository, organizationPort, port,
                Clock.fixed(NOW, ZoneId.of("UTC")));
    }

    @Test
    void getReturnsRealFeaturesAndMaintenanceFromPort() {
        TenantContextHolder.set(registryContext("tenant-1"));
        PlatformSettingsPort port = mock(PlatformSettingsPort.class);
        when(port.currentSettings()).thenReturn(Optional.of(new PlatformSettingsData(
                Map.of("payroll", true, "recruitment", false), true, "Upgrade at 18:00.")));
        when(statutoryRepository.findByTenantId("tenant-1")).thenReturn(Optional.empty());

        TenantSettingsDto response = serviceWithPlatformPort(port).getTenantSettings(manageActor());

        assertEquals(Map.of("payroll", true, "recruitment", false), response.features());
        assertNotNull(response.maintenance());
        assertTrue(response.maintenance().enabled());
        assertEquals("Upgrade at 18:00.", response.maintenance().message());
    }

    @Test
    void getFallsBackToLegacyShapeWhenPortUnavailableOrFailing() {
        TenantContextHolder.set(registryContext("tenant-1"));
        when(statutoryRepository.findByTenantId("tenant-1")).thenReturn(Optional.empty());

        PlatformSettingsPort emptyPort = mock(PlatformSettingsPort.class);
        when(emptyPort.currentSettings()).thenReturn(Optional.empty());
        TenantSettingsDto empty = serviceWithPlatformPort(emptyPort).getTenantSettings(manageActor());
        assertTrue(empty.features().isEmpty());
        assertNull(empty.maintenance());

        PlatformSettingsPort failingPort = mock(PlatformSettingsPort.class);
        when(failingPort.currentSettings()).thenThrow(new RuntimeException("settings down"));
        TenantSettingsServiceImpl failing = serviceWithPlatformPort(failingPort);
        TenantSettingsDto failed = failing.getTenantSettings(manageActor());
        assertTrue(failed.features().isEmpty());
        assertNull(failed.maintenance());
        assertNull(failing.currentMaintenance());
    }

    @Test
    void currentMaintenanceReflectsPortSlice() {
        PlatformSettingsPort port = mock(PlatformSettingsPort.class);
        when(port.currentSettings()).thenReturn(Optional.of(new PlatformSettingsData(
                Map.of(), false, null)));

        MaintenanceDto maintenance = serviceWithPlatformPort(port).currentMaintenance();

        assertNotNull(maintenance);
        assertEquals(false, maintenance.enabled());
        assertNull(maintenance.message());
    }

    @Test
    void patchUnknownTenantRegistryMissIsNotFound() {
        when(tenantRegistry.findBySlug("tenant-1")).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.updateTenantSettings(manageActor(), patchWith(statutoryPatch())));

        assertEquals("NOT_FOUND", ex.errorCode());
        assertEquals(404, ex.status());
        verify(statutoryRepository, never()).save(any());
    }
}
