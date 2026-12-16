package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.platform.tenant.EmployeeShiftAssignmentPort.EmployeeShiftAssignment;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EmployeeShiftAssignmentPortAdapterTest {

    private static final String TENANT = "tenant-1";

    private EmployeeRepository employeeRepository;
    private EmployeeShiftAssignmentPortAdapter adapter;

    @BeforeEach
    void setUp() {
        employeeRepository = mock(EmployeeRepository.class);
        adapter = new EmployeeShiftAssignmentPortAdapter(employeeRepository);
        when(employeeRepository.save(any(Employee.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static Employee employee(String status) {
        Employee e = new Employee();
        e.setId("emp-1");
        e.setTenantId(TENANT);
        e.setEmployeeCode("EMP-0001");
        e.setFirstName("Asha");
        e.setLastName("Rao");
        e.setEmploymentStatus(status);
        e.setJoiningDate("2025-01-01");
        return e;
    }

    @Test
    void assignSetsShiftIdAndSaves() {
        Employee e = employee("ACTIVE");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-1", TENANT))
                .thenReturn(Optional.of(e));

        adapter.assignShift(new EmployeeShiftAssignment(TENANT, "emp-1", "shift-1"));

        assertEquals("shift-1", e.getShiftId());
        assertNotNull(e.getUpdatedAt());
        ArgumentCaptor<Employee> saved = ArgumentCaptor.forClass(Employee.class);
        verify(employeeRepository).save(saved.capture());
        assertEquals("shift-1", saved.getValue().getShiftId());
    }

    @Test
    void nullShiftIdClearsTheExplicitAssignment() {
        Employee e = employee("ACTIVE");
        e.setShiftId("shift-1");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-1", TENANT))
                .thenReturn(Optional.of(e));

        adapter.assignShift(new EmployeeShiftAssignment(TENANT, "emp-1", null));

        assertNull(e.getShiftId());
        verify(employeeRepository).save(e);
    }

    @Test
    void missingEmployeeThrows404() {
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-9", TENANT))
                .thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> adapter.assignShift(new EmployeeShiftAssignment(TENANT, "emp-9", "shift-1")));

        assertEquals(404, ex.status());
        verify(employeeRepository, never()).save(any());
    }

    @Test
    void exitedEmployeeIsRejectedWithoutWriting() {
        Employee e = employee("EXITED");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-1", TENANT))
                .thenReturn(Optional.of(e));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> adapter.assignShift(new EmployeeShiftAssignment(TENANT, "emp-1", "shift-1")));

        assertEquals(400, ex.status());
        assertNull(e.getShiftId());
        verify(employeeRepository, never()).save(any());
    }

    @Test
    void foreignTenantEmployeeIsNotFoundAndNotTouched() {
        // The tenant-scoped lookup does not see another tenant's employee.
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-1", "tenant-2"))
                .thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> adapter.assignShift(new EmployeeShiftAssignment("tenant-2", "emp-1", "shift-1")));

        assertEquals(404, ex.status());
        verify(employeeRepository).findByIdAndTenantIdAndDeletedAtIsNull("emp-1", "tenant-2");
        verify(employeeRepository, never()).save(any());
    }

    @Test
    void blankTenantOrEmployeeIsNotFound() {
        assertThrows(BusinessException.class, () -> adapter.assignShift(null));
        assertThrows(BusinessException.class, () -> adapter.assignShift(new EmployeeShiftAssignment("", "emp-1", "shift-1")));
        assertThrows(BusinessException.class, () -> adapter.assignShift(new EmployeeShiftAssignment(TENANT, " ", "shift-1")));
        verify(employeeRepository, never()).save(any());
    }
}
