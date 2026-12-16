package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.Department;
import com.workzenhr.modules.employees.domain.Designation;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.domain.EmployeeEvent;
import com.workzenhr.platform.tenant.ProbationCandidate;
import com.workzenhr.platform.tenant.ProbationConfirmOutcome;
import com.workzenhr.platform.tenant.ProbationConfirmResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProbationDirectoryAdapterTest {

    private EmployeeRepository employeeRepository;
    private DepartmentRepository departmentRepository;
    private DesignationRepository designationRepository;
    private EmployeeEventRepository eventRepository;
    private ProbationDirectoryAdapter adapter;

    @BeforeEach
    void setUp() {
        employeeRepository = mock(EmployeeRepository.class);
        departmentRepository = mock(DepartmentRepository.class);
        designationRepository = mock(DesignationRepository.class);
        eventRepository = mock(EmployeeEventRepository.class);
        adapter = new ProbationDirectoryAdapter(employeeRepository, departmentRepository,
                designationRepository, eventRepository);
        when(departmentRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc("tenant-1"))
                .thenReturn(List.of());
        when(designationRepository.findByTenantIdAndDeletedAtIsNullOrderByTitleAsc("tenant-1"))
                .thenReturn(List.of());
    }

    private static Employee employee(String id, String status) {
        Employee e = new Employee();
        e.setId(id);
        e.setTenantId("tenant-1");
        e.setEmployeeCode("EMP-0001");
        e.setFirstName("Asha");
        e.setLastName("Rao");
        e.setEmploymentStatus(status);
        e.setJoiningDate("2026-01-05");
        e.setProbationMonths(3);
        return e;
    }

    @Test
    void findOnProbationMapsNamesAndCodesWithBulkLookups() {
        Employee e = employee("emp-1", "PROBATION");
        e.setDepartmentId("dept-1");
        e.setDesignationId("desig-1");
        when(employeeRepository
                .findByTenantIdAndDeletedAtIsNullAndEmploymentStatusOrderByFirstNameAscLastNameAsc(
                        "tenant-1", "PROBATION"))
                .thenReturn(List.of(e));
        Department department = new Department();
        department.setId("dept-1");
        department.setName("Engineering");
        when(departmentRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc("tenant-1"))
                .thenReturn(List.of(department));
        Designation designation = new Designation();
        designation.setId("desig-1");
        designation.setTitle("Engineer");
        when(designationRepository.findByTenantIdAndDeletedAtIsNullOrderByTitleAsc("tenant-1"))
                .thenReturn(List.of(designation));

        List<ProbationCandidate> rows = adapter.findOnProbation("tenant-1");

        assertEquals(1, rows.size());
        ProbationCandidate row = rows.get(0);
        assertEquals("emp-1", row.employeeId());
        assertEquals("Asha Rao", row.employeeName());
        assertEquals("EMP-0001", row.employeeCode());
        assertEquals("Engineering", row.departmentName());
        assertEquals("Engineer", row.designationTitle());
        assertEquals("2026-01-05", row.joiningDate());
        assertEquals(3, row.probationMonths());
        assertEquals(false, row.confirmed());
    }

    @Test
    void findOnProbationWithBlankTenantIsEmptyWithoutQueries() {
        assertTrue(adapter.findOnProbation(" ").isEmpty());
        verify(employeeRepository, never())
                .findByTenantIdAndDeletedAtIsNullAndEmploymentStatusOrderByFirstNameAscLastNameAsc(any(), any());
    }

    @Test
    void confirmTransitionsAProbationRowAndWritesTheEvent() {
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-1", "tenant-1"))
                .thenReturn(Optional.of(employee("emp-1", "PROBATION")));
        when(employeeRepository.confirmProbation(eq("tenant-1"), eq("emp-1"), any(), any())).thenReturn(1);
        Instant effective = Instant.parse("2026-06-15T00:00:00Z");

        ProbationConfirmResult result = adapter.confirmProbation(
                "tenant-1", "emp-1", effective, "Confirmed from probation", "hr@example.com");

        assertEquals(ProbationConfirmOutcome.CONFIRMED, result.outcome());
        assertEquals("Asha Rao", result.employeeName());
        assertEquals("EMP-0001", result.employeeCode());
        ArgumentCaptor<EmployeeEvent> event = ArgumentCaptor.forClass(EmployeeEvent.class);
        verify(eventRepository).save(event.capture());
        assertEquals("STATUS_CHANGE", event.getValue().getType());
        assertEquals("Confirmed from probation", event.getValue().getDetail());
        assertEquals("hr@example.com", event.getValue().getActorEmail());
        assertEquals("tenant-1", event.getValue().getTenantId());
    }

    @Test
    void confirmUnknownOrForeignEmployeeIsNotFound() {
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-x", "tenant-1"))
                .thenReturn(Optional.empty());

        assertEquals(ProbationConfirmOutcome.NOT_FOUND,
                adapter.confirmProbation("tenant-1", "emp-x", Instant.now(), "d", "a@b.c").outcome());
        verify(employeeRepository, never()).confirmProbation(any(), any(), any(), any());
        verify(eventRepository, never()).save(any());
    }

    @Test
    void confirmOnANonProbationRowIsRejected() {
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-1", "tenant-1"))
                .thenReturn(Optional.of(employee("emp-1", "ACTIVE")));

        assertEquals(ProbationConfirmOutcome.NOT_ON_PROBATION,
                adapter.confirmProbation("tenant-1", "emp-1", Instant.now(), "d", "a@b.c").outcome());
        verify(employeeRepository, never()).confirmProbation(any(), any(), any(), any());
        verify(eventRepository, never()).save(any());
    }

    @Test
    void concurrentLostClaimIsReportedAsNotOnProbation() {
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-1", "tenant-1"))
                .thenReturn(Optional.of(employee("emp-1", "PROBATION")));
        when(employeeRepository.confirmProbation(eq("tenant-1"), eq("emp-1"), any(), any())).thenReturn(0);

        assertEquals(ProbationConfirmOutcome.NOT_ON_PROBATION,
                adapter.confirmProbation("tenant-1", "emp-1", Instant.now(), "d", "a@b.c").outcome());
        verify(eventRepository, never()).save(any());
    }
}
