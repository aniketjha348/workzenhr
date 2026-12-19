package com.workzenhr.modules.employees.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.employees.domain.Department;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.platform.tenant.EmployeeRosterPort.RosterMember;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Roster rows for the attendance shift roster: names, codes, department and legacy shift id. */
class EmployeeRosterPortAdapterTest {

    private EmployeeRepository employeeRepository;
    private DepartmentRepository departmentRepository;
    private EmployeeRosterPortAdapter adapter;

    @BeforeEach
    void setUp() {
        employeeRepository = mock(EmployeeRepository.class);
        departmentRepository = mock(DepartmentRepository.class);
        adapter = new EmployeeRosterPortAdapter(employeeRepository, departmentRepository);
    }

    private static Employee employee(String id, String first, String last, String code) {
        Employee e = new Employee();
        e.setId(id);
        e.setTenantId("tenant-1");
        e.setFirstName(first);
        e.setLastName(last);
        e.setEmployeeCode(code);
        return e;
    }

    @Test
    void rosterMapsEmployeesWithDepartmentNamesAndShiftIds() {
        Employee asha = employee("emp-1", "Asha", "Rao", "E-101");
        asha.setDepartmentId("dept-1");
        asha.setShiftId("shift-1");
        Employee vikram = employee("emp-2", "Vikram", "Shah", "E-102");
        when(employeeRepository.findByTenantIdAndDeletedAtIsNullOrderByFirstNameAscLastNameAsc("tenant-1"))
                .thenReturn(List.of(asha, vikram));
        Department dept = new Department();
        dept.setId("dept-1");
        dept.setTenantId("tenant-1");
        dept.setName("Engineering");
        when(departmentRepository.findAllById(any())).thenReturn(List.of(dept));

        List<RosterMember> roster = adapter.roster("tenant-1");

        assertEquals(2, roster.size());
        assertEquals("Asha Rao", roster.get(0).name());
        assertEquals("E-101", roster.get(0).employeeCode());
        assertEquals("Engineering", roster.get(0).departmentName());
        assertEquals("shift-1", roster.get(0).shiftId());
        assertEquals("dept-1", roster.get(0).departmentId());
        assertEquals("Vikram Shah", roster.get(1).name());
        assertEquals(null, roster.get(1).departmentName());
        assertEquals(null, roster.get(1).shiftId());
    }

    @Test
    void deletedOrForeignDepartmentIsIgnored() {
        Employee asha = employee("emp-1", "Asha", "Rao", "E-101");
        asha.setDepartmentId("dept-1");
        when(employeeRepository.findByTenantIdAndDeletedAtIsNullOrderByFirstNameAscLastNameAsc("tenant-1"))
                .thenReturn(List.of(asha));
        Department deleted = new Department();
        deleted.setId("dept-1");
        deleted.setTenantId("tenant-1");
        deleted.setName("Engineering");
        deleted.setDeletedAt(Instant.now());
        when(departmentRepository.findAllById(any())).thenReturn(List.of(deleted));

        List<RosterMember> roster = adapter.roster("tenant-1");

        assertEquals(1, roster.size());
        assertEquals(null, roster.get(0).departmentName());
    }

    @Test
    void blankTenantReturnsEmptyRoster() {
        assertTrue(adapter.roster(null).isEmpty());
        assertTrue(adapter.roster(" ").isEmpty());
        when(employeeRepository.findByTenantIdAndDeletedAtIsNullOrderByFirstNameAscLastNameAsc(eq("tenant-2")))
                .thenReturn(List.of());
        assertTrue(adapter.roster("tenant-2").isEmpty());
    }
}
