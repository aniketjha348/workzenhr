package com.workzenhr.modules.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.attendance.domain.Shift;
import com.workzenhr.modules.attendance.domain.ShiftAssignment;
import com.workzenhr.modules.attendance.domain.ShiftAssignmentSourceType;
import com.workzenhr.modules.attendance.infrastructure.ShiftAssignmentRepository;
import com.workzenhr.modules.attendance.infrastructure.ShiftRepository;
import com.workzenhr.common.BusinessException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Assignment writes (V13): live-shift validation, window rule, employee mirroring, delete. */
@ExtendWith(MockitoExtension.class)
class ShiftAssignmentServiceImplTest {

    private static final String TENANT = "tenant-1";

    @Mock
    private ShiftAssignmentRepository assignmentRepository;

    @Mock
    private ShiftRepository shiftRepository;

    @Mock
    private ShiftAssignmentResolver resolver;

    private ShiftAssignmentServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ShiftAssignmentServiceImpl(
                assignmentRepository, shiftRepository, resolver,
                Clock.fixed(Instant.parse("2026-06-15T04:00:00Z"), java.time.ZoneId.of("UTC")));
        lenient().when(assignmentRepository.save(any())).thenAnswer(inv -> {
            ShiftAssignment row = inv.getArgument(0);
            if (row.getId() == null) {
                row.setId("assign-1");
            }
            return row;
        });
    }

    private ShiftActorContext ctx() {
        return new ShiftActorContext(TENANT, "hr@example.com", "HR");
    }

    private void liveShift(String id) {
        Shift shift = new Shift(TENANT, "General", "09:00", "18:00");
        shift.setId(id);
        lenient().when(shiftRepository.findByIdAndTenantIdAndDeletedAtIsNull(id, TENANT))
                .thenReturn(Optional.of(shift));
    }

    @Test
    void createEmployeeAssignmentMirrorsEmployeeId() {
        liveShift("shift-1");

        EffectiveShiftAssignmentDTO dto = service.createAssignment(ctx(),
                new EffectiveShiftAssignmentCreateRequest(
                        ShiftAssignmentSourceType.EMPLOYEE, "emp-1", "shift-1",
                        LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 31)));

        ArgumentCaptor<ShiftAssignment> captor = ArgumentCaptor.forClass(ShiftAssignment.class);
        verify(assignmentRepository).save(captor.capture());
        assertThat(captor.getValue().getEmployeeId()).isEqualTo("emp-1");
        assertThat(captor.getValue().getSourceId()).isEqualTo("emp-1");
        assertThat(dto.employeeId()).isEqualTo("emp-1");
        assertThat(dto.effectiveTo()).isEqualTo(LocalDate.of(2026, 7, 31));
    }

    @Test
    void createGroupAssignmentLeavesEmployeeIdNull() {
        liveShift("shift-1");

        EffectiveShiftAssignmentDTO dto = service.createAssignment(ctx(),
                new EffectiveShiftAssignmentCreateRequest(
                        ShiftAssignmentSourceType.DEPARTMENT, "dept-9", "shift-1",
                        LocalDate.of(2026, 7, 1), null));

        assertThat(dto.employeeId()).isNull();
        assertThat(dto.sourceType()).isEqualTo(ShiftAssignmentSourceType.DEPARTMENT);
        assertThat(dto.sourceId()).isEqualTo("dept-9");
    }

    @Test
    void createRejectsInvertedWindowAndUnknownShiftWithoutSaving() {
        liveShift("shift-1");
        assertThatThrownBy(() -> service.createAssignment(ctx(),
                        new EffectiveShiftAssignmentCreateRequest(
                                ShiftAssignmentSourceType.EMPLOYEE, "emp-1", "shift-1",
                                LocalDate.of(2026, 7, 31), LocalDate.of(2026, 7, 1))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("must not be before");

        when(shiftRepository.findByIdAndTenantIdAndDeletedAtIsNull("missing", TENANT))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.createAssignment(ctx(),
                        new EffectiveShiftAssignmentCreateRequest(
                                ShiftAssignmentSourceType.EMPLOYEE, "emp-1", "missing",
                                LocalDate.of(2026, 7, 1), null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Shift not found");
        verify(assignmentRepository, never()).save(any());
    }

    @Test
    void deleteAssignmentIsTenantScoped() {
        ShiftAssignment row = new ShiftAssignment(
                TENANT, ShiftAssignmentSourceType.EMPLOYEE, "emp-1", "shift-1", LocalDate.of(2026, 7, 1));
        row.setId("assign-1");
        when(assignmentRepository.findByIdAndTenantId("assign-1", TENANT)).thenReturn(Optional.of(row));

        assertThat(service.deleteAssignment(ctx(), "assign-1")).isTrue();
        verify(assignmentRepository).delete(row);

        when(assignmentRepository.findByIdAndTenantId("missing", TENANT)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.deleteAssignment(ctx(), "missing"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Shift assignment not found");
    }
}
