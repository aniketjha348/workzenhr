package com.workzenhr.modules.performance.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.performance.domain.Goal;
import com.workzenhr.modules.performance.infrastructure.GoalRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.List;
import java.util.Optional;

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

class GoalServiceImplTest {

    private GoalRepository repository;
    private GoalServiceImpl service;

    @BeforeEach
    void setUp() {
        repository = mock(GoalRepository.class);
        service = new GoalServiceImpl(repository);
        when(repository.save(any(Goal.class))).thenAnswer(inv -> {
            Goal goal = inv.getArgument(0);
            if (goal.getId() == null) {
                goal.setId("goal-1");
            }
            return goal;
        });
    }

    private static GoalActorContext employeeCtx() {
        return new GoalActorContext("tenant-1", "emp@example.com", "EMPLOYEE", "emp-1", List.of());
    }

    private static GoalActorContext privilegedCtx() {
        return new GoalActorContext("tenant-1", "hr@example.com", "HR_ADMIN", "emp-hr",
                List.of("performance:read_all"));
    }

    private static GoalActorContext noProfileCtx() {
        return new GoalActorContext("tenant-1", "outsider@example.com", "EMPLOYEE", null, List.of());
    }

    private static Goal goal(String employeeId, double targetValue, double currentValue, String status) {
        Goal goal = new Goal();
        goal.setId("goal-1");
        goal.setTenantId("tenant-1");
        goal.setEmployeeId(employeeId);
        goal.setTitle("Ship onboarding revamp");
        goal.setMetric("Tickets closed");
        goal.setTargetValue(targetValue);
        goal.setCurrentValue(currentValue);
        goal.setProgress(GoalServiceImpl.computeProgress(currentValue, targetValue));
        goal.setStatus(status);
        goal.setQuarter("Q1 2026");
        return goal;
    }

    private static GoalCreateRequestDTO createBody(String employeeId, double target, Double current) {
        return new GoalCreateRequestDTO(employeeId, "Ship onboarding revamp", null, "Tickets closed",
                target, current, null, "Q1 2026", null);
    }

    // ------------------------------------------------------------------
    // Create
    // ------------------------------------------------------------------

    @Test
    void createDerivesProgressAndDefaultsCurrentValueToZero() {
        GoalDTO dto = service.createGoal(employeeCtx(), createBody(null, 100d, null));

        assertEquals("emp-1", dto.employeeId());
        assertEquals(0, dto.progress());
        assertEquals("ON_TRACK", dto.status());
        assertEquals(0d, dto.currentValue());
        // employeeName enrichment is deferred (employees module) — null, never fabricated.
        assertNull(dto.employeeName());
    }

    @Test
    void createRoundsProgressAndAutoCompletesAt100() {
        GoalDTO third = service.createGoal(employeeCtx(), createBody(null, 3d, 1d));
        assertEquals(33, third.progress());
        assertEquals("ON_TRACK", third.status());

        GoalDTO done = service.createGoal(employeeCtx(), createBody(null, 10d, 15d));
        assertEquals(100, done.progress());
        assertEquals("COMPLETED", done.status());
    }

    @Test
    void createForAnotherEmployeeWithoutPrivilegeIsForbidden() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createGoal(employeeCtx(), createBody("emp-2", 100d, 0d)));

        assertEquals(ErrorCodes.FORBIDDEN, ex.errorCode());
        assertEquals(403, ex.status());
        verify(repository, never()).save(any());
    }

    @Test
    void createForAnotherEmployeeWithReadAllIsAllowed() {
        GoalDTO dto = service.createGoal(privilegedCtx(), createBody("emp-2", 100d, 50d));

        assertEquals("emp-2", dto.employeeId());
        assertEquals(50, dto.progress());
    }

    @Test
    void createWithoutEmployeeProfileOrEmployeeIdIsRejected() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createGoal(noProfileCtx(), createBody(null, 100d, 0d)));

        assertEquals("NO_EMPLOYEE_PROFILE", ex.errorCode());
        assertEquals(400, ex.status());
        verify(repository, never()).save(any());
    }

    @Test
    void createWithNonPositiveTargetIsRejected() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createGoal(employeeCtx(), createBody(null, 0d, 0d)));

        assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorCode());
        verify(repository, never()).save(any());
    }

    // ------------------------------------------------------------------
    // List
    // ------------------------------------------------------------------

    @Test
    void listMineScopesToCallerWithQuarterAndNewestFirst() {
        Goal mine = goal("emp-1", 100d, 25d, "ON_TRACK");
        when(repository.findByTenantIdAndEmployeeIdAndQuarter(eq("tenant-1"), eq("emp-1"), eq("Q1 2026"),
                any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(mine), PageRequest.of(0, 50), 1));

        GoalListResponseDTO result = service.listGoals(employeeCtx(),
                new GoalListQueryDTO("mine", "Q1 2026", 1, 50));

        assertEquals(1, result.total());
        assertEquals(1, result.rows().size());
        assertEquals("goal-1", result.rows().get(0).id());
        assertEquals(25, result.rows().get(0).progress());
        assertNull(result.rows().get(0).employeeName());

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findByTenantIdAndEmployeeIdAndQuarter(eq("tenant-1"), eq("emp-1"), eq("Q1 2026"),
                pageable.capture());
        assertEquals(Sort.Direction.DESC, pageable.getValue().getSort().getOrderFor("createdAt").getDirection());
    }

    @Test
    void listMineWithoutEmployeeProfileReturnsEmptyPageWithoutQuerying() {
        GoalListResponseDTO result = service.listGoals(noProfileCtx(),
                new GoalListQueryDTO("mine", null, 1, 50));

        assertTrue(result.rows().isEmpty());
        assertEquals(0, result.total());
    }

    @Test
    void listAllWithoutReadAllIsForbidden() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.listGoals(employeeCtx(), new GoalListQueryDTO("all", null, 1, 50)));

        assertEquals(ErrorCodes.FORBIDDEN, ex.errorCode());
        assertEquals(403, ex.status());
    }

    @Test
    void listAllWithReadAllReturnsTenantGoals() {
        when(repository.findByTenantId(eq("tenant-1"), any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(goal("emp-2", 10d, 10d, "COMPLETED")),
                        PageRequest.of(0, 50), 1));

        GoalListResponseDTO result = service.listGoals(privilegedCtx(),
                new GoalListQueryDTO("all", null, 1, 50));

        assertEquals(1, result.total());
        assertEquals("emp-2", result.rows().get(0).employeeId());
    }

    // ------------------------------------------------------------------
    // Patch
    // ------------------------------------------------------------------

    @Test
    void patchReaching100AutoCompletesOverridingExplicitStatus() {
        when(repository.findByIdAndTenantId("goal-1", "tenant-1"))
                .thenReturn(Optional.of(goal("emp-1", 100d, 10d, "ON_TRACK")));

        GoalDTO dto = service.patchGoal(employeeCtx(), "goal-1",
                new GoalPatchRequestDTO(100d, "AT_RISK"));

        assertEquals(100, dto.progress());
        assertEquals("COMPLETED", dto.status());
    }

    @Test
    void patchDroppingBelow100ReopensCompletedGoal() {
        when(repository.findByIdAndTenantId("goal-1", "tenant-1"))
                .thenReturn(Optional.of(goal("emp-1", 100d, 100d, "COMPLETED")));

        GoalDTO dto = service.patchGoal(employeeCtx(), "goal-1",
                new GoalPatchRequestDTO(40d, null));

        assertEquals(40, dto.progress());
        assertEquals("ON_TRACK", dto.status());
    }

    @Test
    void patchExplicitStatusWinsOverReopen() {
        when(repository.findByIdAndTenantId("goal-1", "tenant-1"))
                .thenReturn(Optional.of(goal("emp-1", 100d, 100d, "COMPLETED")));

        GoalDTO dto = service.patchGoal(employeeCtx(), "goal-1",
                new GoalPatchRequestDTO(40d, "BEHIND"));

        assertEquals("BEHIND", dto.status());
    }

    @Test
    void patchEmptyIsNoChanges() {
        when(repository.findByIdAndTenantId("goal-1", "tenant-1"))
                .thenReturn(Optional.of(goal("emp-1", 100d, 10d, "ON_TRACK")));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.patchGoal(employeeCtx(), "goal-1", new GoalPatchRequestDTO(null, null)));

        assertEquals("NO_CHANGES", ex.errorCode());
        assertEquals(400, ex.status());
        verify(repository, never()).save(any());
    }

    @Test
    void patchOtherEmployeesGoalIsForbidden() {
        when(repository.findByIdAndTenantId("goal-1", "tenant-1"))
                .thenReturn(Optional.of(goal("emp-2", 100d, 10d, "ON_TRACK")));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.patchGoal(employeeCtx(), "goal-1", new GoalPatchRequestDTO(20d, null)));

        assertEquals(ErrorCodes.FORBIDDEN, ex.errorCode());
        verify(repository, never()).save(any());
    }

    @Test
    void patchUnknownGoalIsNotFoundBeforeOwnership() {
        when(repository.findByIdAndTenantId("missing", "tenant-1")).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.patchGoal(employeeCtx(), "missing", new GoalPatchRequestDTO(20d, null)));

        assertEquals(ErrorCodes.NOT_FOUND, ex.errorCode());
        assertEquals(404, ex.status());
        assertEquals("Goal not found.", ex.getMessage());
    }
}
