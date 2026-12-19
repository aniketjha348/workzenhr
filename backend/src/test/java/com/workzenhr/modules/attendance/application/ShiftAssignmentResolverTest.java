package com.workzenhr.modules.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;

import com.workzenhr.modules.attendance.domain.Shift;
import com.workzenhr.modules.attendance.domain.ShiftAssignment;
import com.workzenhr.modules.attendance.domain.ShiftAssignmentSourceType;
import com.workzenhr.modules.attendance.infrastructure.ShiftAssignmentRepository;
import com.workzenhr.modules.attendance.infrastructure.ShiftRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Resolution order (V13): EMPLOYEE &gt; DEPARTMENT &gt; TEAM &gt; LOCATION &gt;
 * DESIGNATION &gt; legacy shiftId &gt; tenant default &gt; static fallback, with
 * effective-window filtering and latest-effective_from wins inside a tier.
 * Rows pointing at deleted shifts are skipped, never resolved.
 */
@ExtendWith(MockitoExtension.class)
class ShiftAssignmentResolverTest {

    private static final String TENANT = "tenant-1";
    private static final LocalDate DATE = LocalDate.of(2026, 6, 15);

    @Mock
    private ShiftAssignmentRepository assignmentRepository;

    @Mock
    private ShiftRepository shiftRepository;

    private final Map<String, List<ShiftAssignment>> rowsBySource = new HashMap<>();
    private final Map<String, Shift> liveShifts = new HashMap<>();
    private Optional<Shift> defaultShift = Optional.empty();

    private ShiftAssignmentResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new ShiftAssignmentResolver(assignmentRepository, shiftRepository);
        lenient().when(assignmentRepository
                        .findByTenantIdAndSourceTypeAndSourceIdInOrderByEffectiveFromDescCreatedAtDesc(
                                any(), any(), any()))
                .thenAnswer(inv -> {
                    ShiftAssignmentSourceType type = inv.getArgument(1);
                    Collection<String> ids = inv.getArgument(2);
                    List<ShiftAssignment> rows = new java.util.ArrayList<>();
                    for (String id : ids) {
                        rows.addAll(rowsBySource.getOrDefault(type.name() + ":" + id, List.of()));
                    }
                    return rows;
                });
        lenient().when(shiftRepository.findByIdAndTenantIdAndDeletedAtIsNull(any(), any()))
                .thenAnswer(inv -> Optional.ofNullable(liveShifts.get(inv.getArgument(0))));
        lenient().when(shiftRepository.findFirstByTenantIdAndDeletedAtIsNullAndIsDefault(any(), any()))
                .thenAnswer(inv -> defaultShift);
    }

    private static Shift shift(String id) {
        Shift shift = new Shift(TENANT, "Shift " + id, "09:00", "18:00");
        shift.setId(id);
        return shift;
    }

    private ShiftAssignment assignment(String id, ShiftAssignmentSourceType type, String sourceId, String shiftId,
                                       LocalDate from, LocalDate to) {
        ShiftAssignment row = new ShiftAssignment(TENANT, type, sourceId, shiftId, from);
        row.setId(id);
        row.setEffectiveTo(to);
        row.setCreatedAt(LocalDateTime.of(2026, 1, 1, 9, 0));
        rowsBySource.computeIfAbsent(type.name() + ":" + sourceId, key -> new java.util.ArrayList<>()).add(row);
        return row;
    }

    private EmployeeAssignmentContext fullContext() {
        return new EmployeeAssignmentContext("emp-1", "dept-1", List.of("team-1"), "loc-1", "des-1", "shift-legacy");
    }

    @Test
    void employeeAssignmentBeatsDepartmentLegacyAndDefault() {
        liveShifts.put("shift-emp", shift("shift-emp"));
        liveShifts.put("shift-dept", shift("shift-dept"));
        liveShifts.put("shift-legacy", shift("shift-legacy"));
        defaultShift = Optional.of(shift("shift-default"));
        assignment("a-emp", ShiftAssignmentSourceType.EMPLOYEE, "emp-1", "shift-emp",
                LocalDate.of(2026, 1, 1), null);
        assignment("a-dept", ShiftAssignmentSourceType.DEPARTMENT, "dept-1", "shift-dept",
                LocalDate.of(2026, 1, 1), null);

        ShiftAssignmentResolver.Resolution resolution = resolver.resolve(TENANT, fullContext(), DATE);

        assertThat(resolution.shift().getId()).isEqualTo("shift-emp");
        assertThat(resolution.source()).isEqualTo(ShiftAssignmentResolver.SOURCE_EMPLOYEE_ASSIGNMENT);
        assertThat(resolution.assignmentId()).isEqualTo("a-emp");
    }

    @Test
    void futureAndExpiredEmployeeRowsFallThroughToDepartment() {
        liveShifts.put("shift-emp", shift("shift-emp"));
        liveShifts.put("shift-dept", shift("shift-dept"));
        assignment("a-future", ShiftAssignmentSourceType.EMPLOYEE, "emp-1", "shift-emp",
                DATE.plusDays(1), null);
        assignment("a-expired", ShiftAssignmentSourceType.EMPLOYEE, "emp-1", "shift-emp",
                LocalDate.of(2026, 1, 1), DATE.minusDays(1));
        assignment("a-dept", ShiftAssignmentSourceType.DEPARTMENT, "dept-1", "shift-dept",
                LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30));

        ShiftAssignmentResolver.Resolution resolution = resolver.resolve(TENANT, fullContext(), DATE);

        assertThat(resolution.shift().getId()).isEqualTo("shift-dept");
        assertThat(resolution.source()).isEqualTo(ShiftAssignmentResolver.SOURCE_DEPARTMENT_ASSIGNMENT);
    }

    @Test
    void teamBeatsLocationBeatsDesignationBeatsLegacy() {
        liveShifts.put("shift-team", shift("shift-team"));
        liveShifts.put("shift-loc", shift("shift-loc"));
        liveShifts.put("shift-des", shift("shift-des"));
        liveShifts.put("shift-legacy", shift("shift-legacy"));
        assignment("a-team", ShiftAssignmentSourceType.TEAM, "team-1", "shift-team",
                LocalDate.of(2026, 1, 1), null);
        assignment("a-loc", ShiftAssignmentSourceType.LOCATION, "loc-1", "shift-loc",
                LocalDate.of(2026, 1, 1), null);
        assignment("a-des", ShiftAssignmentSourceType.DESIGNATION, "des-1", "shift-des",
                LocalDate.of(2026, 1, 1), null);

        assertThat(resolver.resolve(TENANT, fullContext(), DATE).source())
                .isEqualTo(ShiftAssignmentResolver.SOURCE_TEAM_ASSIGNMENT);

        rowsBySource.remove("TEAM:team-1");
        assertThat(resolver.resolve(TENANT, fullContext(), DATE).source())
                .isEqualTo(ShiftAssignmentResolver.SOURCE_LOCATION_ASSIGNMENT);

        rowsBySource.remove("LOCATION:loc-1");
        assertThat(resolver.resolve(TENANT, fullContext(), DATE).source())
                .isEqualTo(ShiftAssignmentResolver.SOURCE_DESIGNATION_ASSIGNMENT);

        rowsBySource.remove("DESIGNATION:des-1");
        ShiftAssignmentResolver.Resolution legacy = resolver.resolve(TENANT, fullContext(), DATE);
        assertThat(legacy.source()).isEqualTo(ShiftAssignmentResolver.SOURCE_LEGACY_SHIFT_ID);
        assertThat(legacy.shift().getId()).isEqualTo("shift-legacy");
    }

    @Test
    void latestEffectiveWinsWithinTierAndDeletedShiftRowsAreSkipped() {
        liveShifts.put("shift-live", shift("shift-live"));
        // Newest row points at a soft-deleted shift (absent from liveShifts).
        assignment("a-new", ShiftAssignmentSourceType.DEPARTMENT, "dept-1", "shift-deleted",
                LocalDate.of(2026, 6, 10), null);
        assignment("a-old", ShiftAssignmentSourceType.DEPARTMENT, "dept-1", "shift-live",
                LocalDate.of(2026, 1, 1), null);

        ShiftAssignmentResolver.Resolution resolution = resolver.resolve(TENANT, fullContext(), DATE);

        assertThat(resolution.shift().getId()).isEqualTo("shift-live");
        assertThat(resolution.assignmentId()).isEqualTo("a-old");
    }

    @Test
    void defaultShiftThenStaticFallbackWhenNothingAssigns() {
        Shift tenantDefault = shift("shift-default");
        tenantDefault.setIsDefault(Boolean.TRUE);
        defaultShift = Optional.of(tenantDefault);

        ShiftAssignmentResolver.Resolution withDefault = resolver.resolve(TENANT, fullContext(), DATE);
        assertThat(withDefault.source()).isEqualTo(ShiftAssignmentResolver.SOURCE_DEFAULT_SHIFT);
        assertThat(withDefault.shift().getId()).isEqualTo("shift-default");

        defaultShift = Optional.empty();
        ShiftAssignmentResolver.Resolution fallback = resolver.resolve(TENANT, fullContext(), DATE);
        assertThat(fallback.source()).isEqualTo(ShiftAssignmentResolver.SOURCE_FALLBACK_SHIFT);
        assertThat(fallback.shift().getId()).isNull();
        assertThat(fallback.shift().getStartTime()).isEqualTo("09:00");
    }

    @Test
    void resolveRangeKeepsAssignmentWhileEffectiveAndFallsBackAfterItEnds() {
        liveShifts.put("shift-dept", shift("shift-dept"));
        assignment("a-dept", ShiftAssignmentSourceType.DEPARTMENT, "dept-1", "shift-dept",
                DATE, DATE.plusDays(2));

        Map<LocalDate, ShiftAssignmentResolver.Resolution> range =
                resolver.resolveRange(TENANT, fullContext(), DATE, DATE.plusDays(3));

        assertThat(range).hasSize(4);
        assertThat(range.get(DATE).shift().getId()).isEqualTo("shift-dept");
        assertThat(range.get(DATE.plusDays(2)).source())
                .isEqualTo(ShiftAssignmentResolver.SOURCE_DEPARTMENT_ASSIGNMENT);
        assertThat(range.get(DATE.plusDays(3)).source())
                .isEqualTo(ShiftAssignmentResolver.SOURCE_FALLBACK_SHIFT);
    }

    @Test
    void resolveRangeRejectsInvertedWindow() {
        assertThatThrownBy(() -> resolver.resolveRange(TENANT, fullContext(), DATE, DATE.minusDays(1)))
                .isInstanceOf(com.workzenhr.common.BusinessException.class)
                .hasMessageContaining("must not be after");
    }
}
