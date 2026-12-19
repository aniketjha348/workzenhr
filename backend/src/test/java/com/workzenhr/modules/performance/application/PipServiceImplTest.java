package com.workzenhr.modules.performance.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.performance.domain.PipPlan;
import com.workzenhr.modules.performance.infrastructure.PipPlanRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PipServiceImplTest {

    private PipPlanRepository repository;
    private PipServiceImpl service;

    @BeforeEach
    void setUp() {
        repository = mock(PipPlanRepository.class);
        service = new PipServiceImpl(repository);
        when(repository.save(any(PipPlan.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static PipCreateRequestDTO createBody(String employeeId) {
        return new PipCreateRequestDTO(employeeId, "emp-mgr", "Improve delivery consistency", "Missed sprints",
                List.of(new PipObjectiveDTO("Ship on time", "90% on-time", "OPEN")),
                "2026-01-01", "2026-03-31",
                List.of(new PipCheckinDTO("2026-02-01", "First check-in", "PENDING")));
    }

    @Test
    void employeeCanCreateTheirOwnPip() {
        PipDTO dto = service.createPip(ReviewCycleServiceImplTest.employee("emp-1"), createBody("emp-1"));

        assertEquals("emp-1", dto.employeeId());
        assertEquals("ACTIVE", dto.outcome());
        assertEquals(1, dto.objectives().size());
        assertEquals(1, dto.checkins().size());
    }

    @Test
    void employeeCannotCreateAPipForSomeoneElse() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createPip(ReviewCycleServiceImplTest.employee("emp-1"), createBody("emp-2")));
        assertEquals(ErrorCodes.FORBIDDEN, ex.errorCode());
    }

    @Test
    void hrCanCreateForAnyone() {
        PipDTO dto = service.createPip(ReviewCycleServiceImplTest.hr(), createBody("emp-2"));
        assertEquals("emp-2", dto.employeeId());
    }

    @Test
    void outcomeIsHrOnly() {
        PipPlan plan = new PipPlan();
        plan.setId("pip-1");
        plan.setTenantId("tenant-1");
        plan.setEmployeeId("emp-1");
        plan.setManagerEmployeeId("emp-mgr");
        plan.setStartDate("2026-01-01");
        plan.setEndDate("2026-03-31");
        plan.setObjectivesJson("[]");
        plan.setCheckinsJson("[]");
        when(repository.findByIdAndTenantId("pip-1", "tenant-1")).thenReturn(Optional.of(plan));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.patchPip(ReviewCycleServiceImplTest.employee("emp-mgr"), "pip-1",
                        new PipPatchRequestDTO(null, null, null, "TERMINATED", "No progress")));
        assertEquals(ErrorCodes.FORBIDDEN, ex.errorCode());

        PipDTO dto = service.patchPip(ReviewCycleServiceImplTest.hr(), "pip-1",
                new PipPatchRequestDTO(null, null, null, "TERMINATED", "No progress"));
        assertEquals("TERMINATED", dto.outcome());
    }

    @Test
    void managerCanUpdateObjectivesButNotOutcome() {
        PipPlan plan = new PipPlan();
        plan.setId("pip-1");
        plan.setTenantId("tenant-1");
        plan.setEmployeeId("emp-1");
        plan.setManagerEmployeeId("emp-mgr");
        plan.setStartDate("2026-01-01");
        plan.setEndDate("2026-03-31");
        plan.setObjectivesJson("[]");
        plan.setCheckinsJson("[]");
        plan.setOutcome("ACTIVE");
        when(repository.findByIdAndTenantId("pip-1", "tenant-1")).thenReturn(Optional.of(plan));

        PipDTO dto = service.patchPip(ReviewCycleServiceImplTest.employee("emp-mgr"), "pip-1",
                new PipPatchRequestDTO(
                        List.of(new PipObjectiveDTO("Ship on time", "90%", "MET")),
                        null, "2026-04-30", null, null));

        assertEquals("2026-04-30", dto.endDate());
        assertEquals("MET", dto.objectives().get(0).status());
        assertEquals("ACTIVE", dto.outcome());
    }

    @Test
    void invalidDateRangeIsRejected() {
        PipCreateRequestDTO body = new PipCreateRequestDTO("emp-1", null, "Improve", null,
                List.of(new PipObjectiveDTO("Ship", null, "OPEN")),
                "2026-03-01", "2026-02-01", List.of());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createPip(ReviewCycleServiceImplTest.hr(), body));
        assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorCode());
    }
}
