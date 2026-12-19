package com.workzenhr.modules.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.attendance.domain.AutoCheckOutMode;
import com.workzenhr.modules.attendance.domain.Shift;
import com.workzenhr.modules.attendance.domain.ShiftType;
import com.workzenhr.modules.attendance.infrastructure.ShiftRepository;
import com.workzenhr.common.BusinessException;
import com.workzenhr.platform.tenant.EmployeeShiftAssignmentPort;
import com.workzenhr.platform.tenant.EmployeeShiftAssignmentPort.EmployeeShiftAssignment;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

/**
 * Shift rules mirror TS: single-default invariant (creating/promoting a
 * default demotes the others), start != end on merged values, the
 * only-default delete guard, promote-oldest on default deletion, and soft
 * delete clearing isDefault. Assignment writes employees-owned
 * {@code Employee.shiftId} through {@link EmployeeShiftAssignmentPort}; without
 * a deployed adapter it is refused honestly rather than faked.
 */
@ExtendWith(MockitoExtension.class)
class ShiftServiceImplTest {

    private static final String TENANT = "tenant-1";

    @Mock
    private ShiftRepository shiftRepository;

    @Mock
    private EmployeeShiftAssignmentPort shiftAssignmentPort;

    @Mock
    private ObjectProvider<EmployeeShiftAssignmentPort> shiftAssignmentProvider;

    private ShiftServiceImpl service;

    @BeforeEach
    void setUp() {
        lenient().when(shiftAssignmentProvider.getIfAvailable()).thenReturn(shiftAssignmentPort);
        service = new ShiftServiceImpl(
                shiftRepository, Clock.fixed(Instant.parse("2026-06-15T04:00:00Z"), ZoneId.of("UTC")),
                shiftAssignmentProvider);
        lenient().when(shiftRepository.save(any())).thenAnswer(inv -> {
            Shift shift = inv.getArgument(0);
            if (shift.getId() == null) {
                shift.setId("shift-new");
            }
            return shift;
        });
        lenient()
                .when(shiftRepository.existsByTenantIdAndNameAndDeletedAtIsNull(any(), any()))
                .thenReturn(false);
    }

    private ShiftActorContext ctx() {
        return new ShiftActorContext(TENANT, "hr@example.com", "HR");
    }

    private static Shift shift(String id, String name, boolean isDefault, LocalDateTime createdAt) {
        Shift shift = new Shift(TENANT, name, "09:00", "18:00");
        shift.setId(id);
        shift.setIsDefault(isDefault);
        shift.setCreatedAt(createdAt);
        return shift;
    }

    @Test
    void createDefaultShiftDemotesExistingDefault() {
        Shift existingDefault = shift("shift-1", "General", true, LocalDateTime.of(2026, 1, 1, 9, 0));
        when(shiftRepository.findByTenantIdAndDeletedAtIsNullOrderByIsDefaultDescNameAsc(TENANT))
                .thenReturn(List.of(existingDefault));

        ShiftDTO dto = service.createShift(
                ctx(), new ShiftCreateRequest("Night", "22:00", "06:00", null, null, null, true,
                        null, null, null, null, null, null, null, null));

        assertThat(existingDefault.getIsDefault()).isFalse();
        assertThat(dto.isDefault()).isTrue();
        assertThat(dto.name()).isEqualTo("Night");
        assertThat(dto.breakMinutes()).isEqualTo(60);
        assertThat(dto.graceMinutes()).isEqualTo(15);
        assertThat(dto.overtimeAfterMinutes()).isEqualTo(45);
        assertThat(dto.tenantId()).isEqualTo(TENANT);
    }

    @Test
    void createRejectsStartEqualEndAndDuplicateName() {
        assertThatThrownBy(() -> service.createShift(
                        ctx(), new ShiftCreateRequest("Broken", "09:00", "09:00", null, null, null, false,
                                null, null, null, null, null, null, null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("end time must differ");

        when(shiftRepository.existsByTenantIdAndNameAndDeletedAtIsNull(TENANT, "General")).thenReturn(true);
        assertThatThrownBy(() -> service.createShift(
                        ctx(), new ShiftCreateRequest("General", "09:00", "17:00", null, null, null, false,
                                null, null, null, null, null, null, null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("already exists");
    }

    @Test
    void patchPromoteToDefaultDemotesOthers() {
        Shift currentDefault = shift("shift-1", "General", true, LocalDateTime.of(2026, 1, 1, 9, 0));
        Shift target = shift("shift-2", "Night", false, LocalDateTime.of(2026, 2, 1, 9, 0));
        when(shiftRepository.findByIdAndTenantIdAndDeletedAtIsNull("shift-2", TENANT))
                .thenReturn(Optional.of(target));
        when(shiftRepository.findByTenantIdAndDeletedAtIsNullOrderByIsDefaultDescNameAsc(TENANT))
                .thenReturn(List.of(currentDefault, target));

        ShiftDTO dto = service.patchShift(
                ctx(), "shift-2", new ShiftPatchRequest(null, null, null, null, null, null, true,
                        null, null, null, null, null, null, null, null));

        assertThat(currentDefault.getIsDefault()).isFalse();
        assertThat(dto.isDefault()).isTrue();
    }

    @Test
    void patchRejectsMergedStartEqualEnd() {
        Shift target = shift("shift-2", "Night", false, LocalDateTime.of(2026, 2, 1, 9, 0));
        target.setStartTime("22:00");
        when(shiftRepository.findByIdAndTenantIdAndDeletedAtIsNull("shift-2", TENANT))
                .thenReturn(Optional.of(target));

        // Patching only endTime to the stored startTime must be rejected on merged values.
        assertThatThrownBy(() -> service.patchShift(
                        ctx(), "shift-2", new ShiftPatchRequest(null, null, "22:00", null, null, null, null,
                                null, null, null, null, null, null, null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("end time must differ");
    }

    @Test
    void deleteOnlyDefaultShiftIsRefused() {
        Shift only = shift("shift-1", "General", true, LocalDateTime.of(2026, 1, 1, 9, 0));
        when(shiftRepository.findByIdAndTenantIdAndDeletedAtIsNull("shift-1", TENANT))
                .thenReturn(Optional.of(only));
        when(shiftRepository.countByTenantIdAndDeletedAtIsNull(TENANT)).thenReturn(1L);

        assertThatThrownBy(() -> service.deleteShift(ctx(), "shift-1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("only shift and it is the default");
        assertThat(only.getDeletedAt()).isNull();
    }

    @Test
    void deleteDefaultPromotesOldestRemainingAndSoftDeletes() {
        Shift doomed = shift("shift-1", "General", true, LocalDateTime.of(2026, 1, 1, 9, 0));
        Shift oldest = shift("shift-2", "Morning", false, LocalDateTime.of(2026, 2, 1, 9, 0));
        Shift newer = shift("shift-3", "Night", false, LocalDateTime.of(2026, 3, 1, 9, 0));
        when(shiftRepository.findByIdAndTenantIdAndDeletedAtIsNull("shift-1", TENANT))
                .thenReturn(Optional.of(doomed));
        when(shiftRepository.countByTenantIdAndDeletedAtIsNull(TENANT)).thenReturn(3L);
        when(shiftRepository.findByTenantIdAndDeletedAtIsNullOrderByCreatedAtAsc(TENANT))
                .thenReturn(List.of(oldest, newer));

        boolean ok = service.deleteShift(ctx(), "shift-1");

        assertThat(ok).isTrue();
        assertThat(doomed.getDeletedAt()).isNotNull();
        assertThat(doomed.getIsDefault()).isFalse();
        assertThat(oldest.getIsDefault()).isTrue();
        assertThat(newer.getIsDefault()).isFalse();
    }

    @Test
    void assignShiftValidatesShiftThenDelegatesToEmployeesPortOnce() {
        Shift known = shift("shift-1", "General", true, LocalDateTime.of(2026, 1, 1, 9, 0));
        when(shiftRepository.findByIdAndTenantIdAndDeletedAtIsNull("shift-1", TENANT))
                .thenReturn(Optional.of(known));

        ShiftAssignmentDTO dto = service.assignShift(ctx(), new ShiftAssignRequest("emp-1", "shift-1"));

        ArgumentCaptor<EmployeeShiftAssignment> captor = ArgumentCaptor.forClass(EmployeeShiftAssignment.class);
        verify(shiftAssignmentPort).assignShift(captor.capture());
        assertThat(captor.getValue().tenantId()).isEqualTo(TENANT);
        assertThat(captor.getValue().employeeId()).isEqualTo("emp-1");
        assertThat(captor.getValue().shiftId()).isEqualTo("shift-1");
        assertThat(dto.employeeId()).isEqualTo("emp-1");
        assertThat(dto.shiftId()).isEqualTo("shift-1");
        assertThat(dto.shiftName()).isEqualTo("General");
    }

    @Test
    void assignShiftWithNullShiftIdClearsThroughThePort() {
        ShiftAssignmentDTO dto = service.assignShift(ctx(), new ShiftAssignRequest("emp-1", null));

        ArgumentCaptor<EmployeeShiftAssignment> captor = ArgumentCaptor.forClass(EmployeeShiftAssignment.class);
        verify(shiftAssignmentPort).assignShift(captor.capture());
        assertThat(captor.getValue().shiftId()).isNull();
        assertThat(dto.shiftId()).isNull();
        assertThat(dto.shiftName()).isNull();
        verify(shiftRepository, never()).findByIdAndTenantIdAndDeletedAtIsNull(any(), any());
    }

    @Test
    void assignShiftRejectsUnknownShiftWithoutTouchingThePort() {
        when(shiftRepository.findByIdAndTenantIdAndDeletedAtIsNull("missing", TENANT))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.assignShift(ctx(), new ShiftAssignRequest("emp-1", "missing")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Shift not found");
        verify(shiftAssignmentPort, never()).assignShift(any());
    }

    @Test
    void assignShiftWithoutDeployedAdapterIsRefusedHonestly() {
        ShiftServiceImpl noAdapter = new ShiftServiceImpl(
                shiftRepository, Clock.fixed(Instant.parse("2026-06-15T04:00:00Z"), ZoneId.of("UTC")));
        ObjectProvider<EmployeeShiftAssignmentPort> emptyProvider = mock(ObjectProvider.class);
        when(emptyProvider.getIfAvailable()).thenReturn(null);

        assertThatThrownBy(() -> noAdapter.assignShift(ctx(), new ShiftAssignRequest("emp-1", null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Shift assignment unavailable")
                .hasMessageNotContaining("not yet implemented");

        ShiftServiceImpl withEmptyProvider = new ShiftServiceImpl(
                shiftRepository, Clock.fixed(Instant.parse("2026-06-15T04:00:00Z"), ZoneId.of("UTC")),
                emptyProvider);
        assertThatThrownBy(() -> withEmptyProvider.assignShift(ctx(), new ShiftAssignRequest("emp-1", null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Shift assignment unavailable");
    }

    @Test
    void createPersistsV13ManagementFieldsAndNormalizesThem() {
        ShiftDTO dto = service.createShift(ctx(), new ShiftCreateRequest(
                "Flexi", "09:00", "18:00", null, null, null, false,
                ShiftType.FLEXIBLE, "10:00", "16:00", AutoCheckOutMode.AT_SHIFT_END, "18:00",
                480, 240, List.of(6, 0, 0)));

        assertThat(dto.shiftType()).isEqualTo(ShiftType.FLEXIBLE);
        assertThat(dto.coreStartTime()).isEqualTo("10:00");
        assertThat(dto.coreEndTime()).isEqualTo("16:00");
        assertThat(dto.autoCheckOutMode()).isEqualTo(AutoCheckOutMode.AT_SHIFT_END);
        // AT_SHIFT_END carries no value (DB CHECK shape); the supplied value is cleared.
        assertThat(dto.autoCheckOutValue()).isNull();
        assertThat(dto.expectedHoursMinutes()).isEqualTo(480);
        assertThat(dto.halfDayThresholdMinutes()).isEqualTo(240);
        assertThat(dto.weeklyOffDays()).containsExactly(0, 6);
    }

    @Test
    void createRejectsAutoCheckOutModeWithoutValidValueAndHalfDayAboveExpected() {
        assertThatThrownBy(() -> service.createShift(ctx(), new ShiftCreateRequest(
                        "Auto", "09:00", "18:00", null, null, null, false,
                        null, null, null, AutoCheckOutMode.FIXED_TIME, null, null, null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("autoCheckOutValue is required");

        assertThatThrownBy(() -> service.createShift(ctx(), new ShiftCreateRequest(
                        "Auto", "09:00", "18:00", null, null, null, false,
                        null, null, null, AutoCheckOutMode.AFTER_DURATION, "soon", null, null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("minutes between 1 and 1440");

        assertThatThrownBy(() -> service.createShift(ctx(), new ShiftCreateRequest(
                        "Auto", "09:00", "18:00", null, null, null, false,
                        null, null, null, null, null, 240, 480, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("must not exceed expected hours");
    }

    @Test
    void patchSwitchingAutoCheckOutToNoneClearsStoredValue() {
        Shift existing = shift("shift-1", "General", true, LocalDateTime.of(2026, 1, 1, 9, 0));
        existing.setAutoCheckOutMode(AutoCheckOutMode.FIXED_TIME);
        existing.setAutoCheckOutValue("18:30");
        when(shiftRepository.findByIdAndTenantIdAndDeletedAtIsNull("shift-1", TENANT))
                .thenReturn(Optional.of(existing));

        ShiftDTO dto = service.patchShift(ctx(), "shift-1", new ShiftPatchRequest(
                null, null, null, null, null, null, null,
                null, null, null, AutoCheckOutMode.NONE, null, null, null, null));

        assertThat(dto.autoCheckOutMode()).isEqualTo(AutoCheckOutMode.NONE);
        assertThat(dto.autoCheckOutValue()).isNull();
        assertThat(existing.getAutoCheckOutValue()).isNull();
    }

    @Test
    void listShiftsLeavesEmployeesOwnedRosterUnknownNotZero() {
        Shift general = shift("shift-1", "General", true, LocalDateTime.of(2026, 1, 1, 9, 0));
        when(shiftRepository.findByTenantIdAndDeletedAtIsNullOrderByIsDefaultDescNameAsc(TENANT))
                .thenReturn(List.of(general));

        ShiftListResponse response = service.listShifts(ctx());

        assertThat(response.rows()).hasSize(1);
        assertThat(response.rows().get(0).assignedCount()).isNull();
        assertThat(response.roster().rows()).isEmpty();
        assertThat(response.roster().total()).isNull();
        verify(shiftRepository).findByTenantIdAndDeletedAtIsNullOrderByIsDefaultDescNameAsc(TENANT);
    }

    @Test
    void listShiftsFillsRosterCountsAndShiftNamesFromRosterPort() {
        Shift general = shift("shift-1", "General", true, LocalDateTime.of(2026, 1, 1, 9, 0));
        Shift night = shift("shift-2", "Night", false, LocalDateTime.of(2026, 2, 1, 9, 0));
        when(shiftRepository.findByTenantIdAndDeletedAtIsNullOrderByIsDefaultDescNameAsc(TENANT))
                .thenReturn(List.of(general, night));
        service.setRosterPort(tenantId -> List.of(
                new com.workzenhr.platform.tenant.EmployeeRosterPort.RosterMember(
                        "emp-1", "Asha Rao", "E-101", "Engineering", "shift-2", "dept-1", "loc-1", "des-1"),
                new com.workzenhr.platform.tenant.EmployeeRosterPort.RosterMember(
                        "emp-2", "Vikram Shah", "E-102", null, null, null, null, null)));

        ShiftListResponse response = service.listShifts(new ShiftActorContext(
                TENANT, "hr@example.com", "HR_ADMIN", List.of("attendance:manage_shifts")));

        assertThat(response.rows()).hasSize(2);
        ShiftDTO generalRow = response.rows().stream().filter(r -> r.id().equals("shift-1")).findFirst().orElseThrow();
        ShiftDTO nightRow = response.rows().stream().filter(r -> r.id().equals("shift-2")).findFirst().orElseThrow();
        // Default shift counts members with no explicit shift; explicit members count on their shift.
        assertThat(generalRow.assignedCount()).isEqualTo(1);
        assertThat(nightRow.assignedCount()).isEqualTo(1);
        assertThat(response.roster().total()).isEqualTo(2L);
        assertThat(response.roster().rows()).hasSize(2);
        assertThat(response.roster().rows().get(0).name()).isEqualTo("Asha Rao");
        assertThat(response.roster().rows().get(0).shiftName()).isEqualTo("Night");
        assertThat(response.roster().rows().get(1).shiftId()).isNull();
        assertThat(response.roster().rows().get(1).shiftName()).isNull();
    }

    @Test
    void listShiftsHidesEmployeeRosterFromEssWithoutWorkspaceAttendancePermission() {
        // SEC-02: shift definitions stay readable (swap pickers), but the
        // tenant-wide roster (names/codes/departments) must not be disclosed.
        Shift general = shift("shift-1", "General", true, LocalDateTime.of(2026, 1, 1, 9, 0));
        when(shiftRepository.findByTenantIdAndDeletedAtIsNullOrderByIsDefaultDescNameAsc(TENANT))
                .thenReturn(List.of(general));
        service.setRosterPort(tenantId -> {
            throw new AssertionError("roster must not be queried for an unprivileged caller");
        });

        ShiftListResponse response = service.listShifts(new ShiftActorContext(
                TENANT, "employee@example.com", "EMPLOYEE", List.of("attendance:request_wfh")));

        assertThat(response.rows()).hasSize(1);
        assertThat(response.roster().rows()).isEmpty();
        assertThat(response.roster().total()).isNull();
    }
}
