package com.workzenhr.modules.assets.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.assets.domain.Asset;
import com.workzenhr.modules.assets.domain.AssetAssignment;
import com.workzenhr.modules.assets.domain.AssetCategory;
import com.workzenhr.modules.assets.domain.AssetReturnCondition;
import com.workzenhr.modules.assets.domain.AssetStatus;
import com.workzenhr.modules.assets.infrastructure.AssetAssignmentRepository;
import com.workzenhr.modules.assets.infrastructure.AssetRepository;
import com.workzenhr.platform.tenant.TenantAuditPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AssetServiceImplTest {

    private static final AssetActorContext CTX = new AssetActorContext("tenant-1", "hr@example.com", "ADMIN");

    private AssetRepository assets;
    private AssetAssignmentRepository assignments;
    private AssetServiceImpl service;

    @BeforeEach
    void setUp() {
        assets = mock(AssetRepository.class);
        assignments = mock(AssetAssignmentRepository.class);
        service = new AssetServiceImpl(assets, assignments);
    }

    @Test
    void createAppliesDefaultsAndTrimsFields() {
        when(assets.save(any(Asset.class))).thenAnswer(invocation -> invocation.getArgument(0));

        AssetDTO dto = service.createAsset(CTX, new AssetCreateRequest(
                "  MacBook Pro  ", null, " SN-1 ", " Apple ", null, "2026-01-15",
                new BigDecimal("250000.00"), null));

        assertEquals("MacBook Pro", dto.name());
        assertEquals(AssetCategory.LAPTOP, dto.category());
        assertEquals(AssetStatus.AVAILABLE, dto.status());
        assertEquals("2026-01-15", dto.purchaseDate());
        assertEquals("SN-1", dto.serialNumber());
        assertEquals(0L, dto.assignmentCount());
        assertNull(dto.assignedToEmployeeId());
    }

    @Test
    void createRejectsDuplicateSerial() {
        when(assets.existsByTenantIdAndSerialNumberIgnoreCaseAndDeletedAtIsNull("tenant-1", "SN-1"))
                .thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.createAsset(
                CTX, new AssetCreateRequest("Laptop", null, "SN-1", null, null, null, null, null)));

        assertEquals(ErrorCodes.CONFLICT, ex.errorCode());
        assertEquals(409, ex.status());
        verify(assets, never()).save(any(Asset.class));
    }

    @Test
    void createRejectsImpossibleCalendarDate() {
        BusinessException ex = assertThrows(BusinessException.class, () -> service.createAsset(
                CTX, new AssetCreateRequest("Laptop", null, null, null, null, "2026-02-30", null, null)));

        assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorCode());
        assertEquals(400, ex.status());
    }

    @Test
    void createRejectsNegativeValue() {
        BusinessException ex = assertThrows(BusinessException.class, () -> service.createAsset(
                CTX, new AssetCreateRequest("Laptop", null, null, null, null, null, new BigDecimal("-1"), null)));

        assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorCode());
    }

    @Test
    void createRejectsMissingTenant() {
        AssetActorContext anonymous = new AssetActorContext(" ", null, null);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.createAsset(
                anonymous, new AssetCreateRequest("Laptop", null, null, null, null, null, null, null)));

        assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorCode());
    }

    @Test
    void listDefaultsToFirstPageOfTwentyWithOpenAssignmentAndHistoryCount() {
        Asset asset = asset("asset-1", AssetStatus.ASSIGNED);
        when(assets.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(asset)));
        AssetAssignment open = assignment("assign-1", "asset-1", "emp-1", null);
        when(assignments.findByTenantIdAndAssetIdInOrderByAssignedAtDesc(anyString(), anyCollection()))
                .thenReturn(List.of(open, assignment("assign-0", "asset-1", "emp-0", LocalDateTime.now())));

        AssetListResponse response = service.listAssets(CTX, new AssetListQuery(null, null, null, null, null));

        assertEquals(1, response.rows().size());
        assertEquals(1, response.page());
        assertEquals(20, response.pageSize());
        assertEquals("emp-1", response.rows().get(0).assignedToEmployeeId());
        assertEquals(2L, response.rows().get(0).assignmentCount());

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(assets).findAll(any(Specification.class), pageable.capture());
        assertEquals(0, pageable.getValue().getPageNumber());
        assertEquals(20, pageable.getValue().getPageSize());
        assertTrue(pageable.getValue().getSort().getOrderFor("createdAt").isDescending());
    }

    @Test
    void listWithEmployeeIdNarrowsToCurrentlyAssignedAssets() {
        Asset asset = asset("asset-1", AssetStatus.ASSIGNED);
        when(assignments.findByTenantIdAndEmployeeIdAndReturnedAtIsNull(anyString(), eq("emp-1")))
                .thenReturn(List.of(assignment("assign-1", "asset-1", "emp-1", null)));
        when(assets.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(asset)));
        when(assignments.findByTenantIdAndAssetIdInOrderByAssignedAtDesc(anyString(), anyCollection()))
                .thenReturn(List.of(assignment("assign-1", "asset-1", "emp-1", null)));

        AssetListResponse response = service.listAssets(CTX,
                new AssetListQuery(null, null, null, null, null, " emp-1 "));

        assertEquals(1, response.rows().size());
        assertEquals("emp-1", response.rows().get(0).assignedToEmployeeId());
        verify(assignments).findByTenantIdAndEmployeeIdAndReturnedAtIsNull("tenant-1", "emp-1");
    }

    @Test
    void patchRetiresAvailableAsset() {
        Asset available = asset("asset-1", AssetStatus.AVAILABLE);
        Asset retired = asset("asset-1", AssetStatus.RETIRED);
        when(assets.findByIdAndTenantIdAndDeletedAtIsNull("asset-1", "tenant-1"))
                .thenReturn(Optional.of(available), Optional.of(retired));
        when(assets.transitionStatus("asset-1", "tenant-1", AssetStatus.AVAILABLE, AssetStatus.RETIRED))
                .thenReturn(1);
        when(assets.save(any(Asset.class))).thenAnswer(invocation -> invocation.getArgument(0));

        AssetDTO dto = service.patchAsset(CTX, "asset-1",
                new AssetPatchRequest(null, null, null, null, null, null, null, null, AssetStatus.RETIRED));

        assertEquals(AssetStatus.RETIRED, dto.status());
    }

    @Test
    void patchRejectsUnsupportedStatusChange() {
        Asset available = asset("asset-1", AssetStatus.AVAILABLE);
        when(assets.findByIdAndTenantIdAndDeletedAtIsNull("asset-1", "tenant-1"))
                .thenReturn(Optional.of(available));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.patchAsset(
                CTX, "asset-1",
                new AssetPatchRequest(null, null, null, null, null, null, null, null, AssetStatus.ASSIGNED)));

        assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorCode());
        verify(assets, never()).transitionStatus(anyString(), anyString(), any(), any());
    }

    @Test
    void patchReportsConflictWhenAssetIsAssigned() {
        Asset assigned = asset("asset-1", AssetStatus.ASSIGNED);
        when(assets.findByIdAndTenantIdAndDeletedAtIsNull("asset-1", "tenant-1"))
                .thenReturn(Optional.of(assigned));
        when(assets.transitionStatus("asset-1", "tenant-1", AssetStatus.AVAILABLE, AssetStatus.RETIRED))
                .thenReturn(0);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.patchAsset(
                CTX, "asset-1",
                new AssetPatchRequest(null, null, null, null, null, null, null, null, AssetStatus.RETIRED)));

        assertEquals(ErrorCodes.CONFLICT, ex.errorCode());
    }

    @Test
    void deleteIsBlockedWhileAnAssignmentIsOpen() {
        Asset assigned = asset("asset-1", AssetStatus.ASSIGNED);
        when(assets.findByIdAndTenantIdAndDeletedAtIsNull("asset-1", "tenant-1"))
                .thenReturn(Optional.of(assigned));
        when(assignments.findFirstByTenantIdAndAssetIdAndReturnedAtIsNullOrderByAssignedAtDesc(
                "tenant-1", "asset-1"))
                .thenReturn(Optional.of(assignment("assign-1", "asset-1", "emp-1", null)));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.deleteAsset(CTX, "asset-1"));

        assertEquals(ErrorCodes.CONFLICT, ex.errorCode());
        verify(assets, never()).softDelete(anyString(), anyString());
    }

    @Test
    void deleteSoftDeletesAnUnassignedAsset() {
        Asset available = asset("asset-1", AssetStatus.AVAILABLE);
        when(assets.findByIdAndTenantIdAndDeletedAtIsNull("asset-1", "tenant-1"))
                .thenReturn(Optional.of(available));
        when(assets.softDelete("asset-1", "tenant-1")).thenReturn(1);

        service.deleteAsset(CTX, "asset-1");

        verify(assets).softDelete("asset-1", "tenant-1");
    }

    @Test
    void allocateRejectsAssetThatIsNotAvailable() {
        Asset assigned = asset("asset-1", AssetStatus.ASSIGNED);
        when(assets.findByIdAndTenantIdAndDeletedAtIsNull("asset-1", "tenant-1"))
                .thenReturn(Optional.of(assigned));
        when(assets.transitionStatus("asset-1", "tenant-1", AssetStatus.AVAILABLE, AssetStatus.ASSIGNED))
                .thenReturn(0);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.allocateAsset(
                CTX, "asset-1", new AssetAllocateRequest("emp-1", null)));

        assertEquals(ErrorCodes.CONFLICT, ex.errorCode());
        verify(assignments, never()).save(any(AssetAssignment.class));
    }

    @Test
    void allocateOpensAssignmentWithActorAsAssigner() {
        Asset available = asset("asset-1", AssetStatus.AVAILABLE);
        Asset assigned = asset("asset-1", AssetStatus.ASSIGNED);
        when(assets.findByIdAndTenantIdAndDeletedAtIsNull("asset-1", "tenant-1"))
                .thenReturn(Optional.of(available), Optional.of(assigned));
        when(assets.transitionStatus("asset-1", "tenant-1", AssetStatus.AVAILABLE, AssetStatus.ASSIGNED))
                .thenReturn(1);
        when(assignments.save(any(AssetAssignment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AssetDTO dto = service.allocateAsset(CTX, "asset-1",
                new AssetAllocateRequest(" emp-1 ", "Handed over on day one"));

        assertEquals(AssetStatus.ASSIGNED, dto.status());
        assertEquals("emp-1", dto.assignedToEmployeeId());

        ArgumentCaptor<AssetAssignment> saved = ArgumentCaptor.forClass(AssetAssignment.class);
        verify(assignments).save(saved.capture());
        assertEquals("tenant-1", saved.getValue().getTenantId());
        assertEquals("emp-1", saved.getValue().getEmployeeId());
        assertEquals("hr@example.com", saved.getValue().getAssignedBy());
        assertEquals("Handed over on day one", saved.getValue().getNote());
        assertNull(saved.getValue().getReturnedAt());
    }

    @Test
    void returnGoodReopensAsset() {
        Asset assigned = asset("asset-1", AssetStatus.ASSIGNED);
        Asset returned = asset("asset-1", AssetStatus.AVAILABLE);
        when(assets.findByIdAndTenantIdAndDeletedAtIsNull("asset-1", "tenant-1"))
                .thenReturn(Optional.of(assigned), Optional.of(returned));
        when(assignments.findFirstByTenantIdAndAssetIdAndReturnedAtIsNullOrderByAssignedAtDesc(
                "tenant-1", "asset-1"))
                .thenReturn(Optional.of(assignment("assign-1", "asset-1", "emp-1", null)));
        when(assignments.close(eq("assign-1"), eq("tenant-1"), any(LocalDateTime.class),
                eq(AssetReturnCondition.GOOD), anyString()))
                .thenReturn(1);
        when(assets.transitionStatus("asset-1", "tenant-1", AssetStatus.ASSIGNED, AssetStatus.AVAILABLE))
                .thenReturn(1);

        AssetDTO dto = service.returnAsset(CTX, "asset-1",
                new AssetReturnRequest(AssetReturnCondition.GOOD, "Looks fine"));

        assertEquals(AssetStatus.AVAILABLE, dto.status());
        assertNull(dto.assignedToEmployeeId());
    }

    @Test
    void returnDamagedRetiresAsset() {
        Asset assigned = asset("asset-1", AssetStatus.ASSIGNED);
        Asset retired = asset("asset-1", AssetStatus.RETIRED);
        when(assets.findByIdAndTenantIdAndDeletedAtIsNull("asset-1", "tenant-1"))
                .thenReturn(Optional.of(assigned), Optional.of(retired));
        when(assignments.findFirstByTenantIdAndAssetIdAndReturnedAtIsNullOrderByAssignedAtDesc(
                "tenant-1", "asset-1"))
                .thenReturn(Optional.of(assignment("assign-1", "asset-1", "emp-1", null)));
        when(assignments.close(eq("assign-1"), eq("tenant-1"), any(LocalDateTime.class),
                eq(AssetReturnCondition.DAMAGED), anyString()))
                .thenReturn(1);
        when(assets.transitionStatus("asset-1", "tenant-1", AssetStatus.ASSIGNED, AssetStatus.RETIRED))
                .thenReturn(1);

        AssetDTO dto = service.returnAsset(CTX, "asset-1",
                new AssetReturnRequest(AssetReturnCondition.DAMAGED, "Screen cracked"));

        assertEquals(AssetStatus.RETIRED, dto.status());
    }

    @Test
    void returnWithoutOpenAssignmentIsAConflict() {
        Asset assigned = asset("asset-1", AssetStatus.ASSIGNED);
        when(assets.findByIdAndTenantIdAndDeletedAtIsNull("asset-1", "tenant-1"))
                .thenReturn(Optional.of(assigned));
        when(assignments.findFirstByTenantIdAndAssetIdAndReturnedAtIsNullOrderByAssignedAtDesc(
                "tenant-1", "asset-1"))
                .thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class, () -> service.returnAsset(
                CTX, "asset-1", new AssetReturnRequest(AssetReturnCondition.GOOD, null)));

        assertEquals(ErrorCodes.CONFLICT, ex.errorCode());
        verify(assets, never()).transitionStatus(anyString(), anyString(), any(), any());
    }

    @Test
    void unknownAssetIsNotFound() {
        when(assets.findByIdAndTenantIdAndDeletedAtIsNull("missing", "tenant-1")).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.deleteAsset(CTX, "missing"));

        assertEquals(ErrorCodes.NOT_FOUND, ex.errorCode());
        assertEquals(404, ex.status());
    }

    private static Asset asset(String id, AssetStatus status) {
        Asset asset = new Asset();
        asset.setId(id);
        asset.setTenantId("tenant-1");
        asset.setName("MacBook Pro");
        asset.setCategory(AssetCategory.LAPTOP);
        asset.setSerialNumber("SN-1");
        asset.setPurchaseDate(LocalDate.parse("2026-01-15"));
        asset.setValue(new BigDecimal("250000.00"));
        asset.setStatus(status);
        return asset;
    }

    private static AssetAssignment assignment(String id, String assetId, String employeeId,
                                              LocalDateTime returnedAt) {
        AssetAssignment assignment = new AssetAssignment();
        assignment.setId(id);
        assignment.setTenantId("tenant-1");
        assignment.setAssetId(assetId);
        assignment.setEmployeeId(employeeId);
        assignment.setAssignedAt(LocalDateTime.now().minusDays(3));
        assignment.setAssignedBy("hr@example.com");
        assignment.setReturnedAt(returnedAt);
        return assignment;
    }

    // ---------------------------------------------------------------- audit trail

    @Test
    void mutationsWriteTenantAuditRows() {
        TenantAuditPort audit = mock(TenantAuditPort.class);
        AssetServiceImpl audited = new AssetServiceImpl(assets, assignments, audit);
        when(assets.save(any(Asset.class))).thenAnswer(invocation -> invocation.getArgument(0));

        audited.createAsset(CTX, new AssetCreateRequest(
                "Monitor", null, "SN-9", null, null, null, null, null));

        ArgumentCaptor<String> action = ArgumentCaptor.forClass(String.class);
        verify(audit).write(eq("tenant-1"), eq("hr@example.com"), eq("ADMIN"), action.capture(),
                eq("ASSET"), any(), anyString(), any());
        assertEquals("asset.created", action.getValue());
    }

    @Test
    void failedAuditWriteNeverFailsTheMutation() {
        TenantAuditPort audit = mock(TenantAuditPort.class);
        org.mockito.Mockito.doThrow(new IllegalStateException("audit down"))
                .when(audit).write(any(), any(), any(), any(), any(), any(), any(), any());
        AssetServiceImpl audited = new AssetServiceImpl(assets, assignments, audit);
        when(assets.save(any(Asset.class))).thenAnswer(invocation -> invocation.getArgument(0));

        AssetDTO dto = audited.createAsset(CTX, new AssetCreateRequest(
                "Dock", null, "SN-10", null, null, null, null, null));

        assertEquals("Dock", dto.name());
    }

    @Test
    void allocateValidatesEmployeeAndFillsHolderNameWhenProfilePortWired() {
        Asset available = asset("asset-1", AssetStatus.AVAILABLE);
        Asset assigned = asset("asset-1", AssetStatus.ASSIGNED);
        when(assets.findByIdAndTenantIdAndDeletedAtIsNull("asset-1", "tenant-1"))
                .thenReturn(Optional.of(available), Optional.of(available), Optional.of(assigned));
        when(assignments.save(any(AssetAssignment.class))).thenAnswer(inv -> inv.getArgument(0));
        com.workzenhr.platform.tenant.EmployeeProfilePort profiles =
                mock(com.workzenhr.platform.tenant.EmployeeProfilePort.class);
        service.setEmployeeProfilePort(profiles);

        // Unknown / soft-deleted employee -> 404 before any status transition.
        when(profiles.profileById("tenant-1", "emp-missing")).thenReturn(Optional.empty());
        BusinessException missing = assertThrows(BusinessException.class, () -> service.allocateAsset(
                CTX, "asset-1", new AssetAllocateRequest("emp-missing", null)));
        assertEquals(ErrorCodes.NOT_FOUND, missing.errorCode());

        // EXITED employee -> 409 before any status transition.
        when(profiles.profileById("tenant-1", "emp-exit")).thenReturn(Optional.of(
                new com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile(
                        "emp-exit", "Old Timer", "E-9", null, null, null, null, "2026-01-31",
                        null, null, "EXITED")));
        BusinessException exited = assertThrows(BusinessException.class, () -> service.allocateAsset(
                CTX, "asset-1", new AssetAllocateRequest("emp-exit", null)));
        assertEquals(ErrorCodes.CONFLICT, exited.errorCode());

        // Live employee -> allocated with the holder name on the DTO.
        when(assignments.countByTenantIdAndAssetId("tenant-1", "asset-1")).thenReturn(1L);
        when(profiles.profileById("tenant-1", "emp-1")).thenReturn(Optional.of(
                new com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile(
                        "emp-1", "Asha Rao", "E-101", null, null, null, null, null,
                        null, null, "ACTIVE")));
        when(assets.transitionStatus("asset-1", "tenant-1", AssetStatus.AVAILABLE, AssetStatus.ASSIGNED))
                .thenReturn(1);
        AssetDTO dto = service.allocateAsset(CTX, "asset-1", new AssetAllocateRequest("emp-1", null));
        assertEquals("Asha Rao", dto.assignedToName());
    }
}
