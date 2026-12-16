package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.employees.domain.Department;
import com.workzenhr.modules.employees.domain.Designation;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.infrastructure.DepartmentRepository;
import com.workzenhr.modules.employees.infrastructure.DesignationRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Unit tests (Mockito, no Spring/DB) for {@link EssServiceImpl}. */
class EssServiceImplTest {

    private EmployeeRepository employeeRepository;
    private DepartmentRepository departmentRepository;
    private DesignationRepository designationRepository;
    private EssServiceImpl service;

    @BeforeEach
    void setUp() {
        employeeRepository = mock(EmployeeRepository.class);
        departmentRepository = mock(DepartmentRepository.class);
        designationRepository = mock(DesignationRepository.class);
        service = new EssServiceImpl(employeeRepository, departmentRepository, designationRepository);
    }

    @Test
    void fillsOnlyEmployeesOwnedProfileSection() {
        EmployeeActorContext ctx = new EmployeeActorContext(
                "tenant-1", "asha@example.com", "EMPLOYEE", "u-1", "emp-1", List.of());
        Employee e = new Employee();
        e.setId("emp-1");
        e.setTenantId("tenant-1");
        e.setEmployeeCode("EMP-0001");
        e.setFirstName("Asha");
        e.setLastName("Rao");
        e.setDepartmentId("dept-1");
        e.setDesignationId("desig-1");
        e.setJoiningDate("2026-01-05");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(e));

        Department dept = new Department();
        dept.setId("dept-1");
        dept.setName("Engineering");
        when(departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("dept-1"), eq("tenant-1")))
                .thenReturn(Optional.of(dept));
        Designation desig = new Designation();
        desig.setId("desig-1");
        desig.setTitle("SDE");
        when(designationRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("desig-1"), eq("tenant-1")))
                .thenReturn(Optional.of(desig));

        EssResponse response = service.getEss(ctx);

        assertEquals("emp-1", response.profile().employeeId());
        assertEquals("Asha Rao", response.profile().name());
        assertEquals("Engineering", response.profile().department());
        assertEquals("SDE", response.profile().designation());
        assertEquals("2026-01-05", response.profile().joiningDate());
        // Other-module sections stay null/empty per DTO design (never fabricated).
        assertNull(response.todayAttendance());
        assertTrue(response.balances().isEmpty());
        assertTrue(response.myRequests().isEmpty());
        assertTrue(response.payslips().isEmpty());
        assertTrue(response.announcements().isEmpty());
        assertTrue(response.holidays().isEmpty());
    }

    @Test
    void missingEmployeeIdInContextRejected() {
        EmployeeActorContext ctx = new EmployeeActorContext(
                "tenant-1", "x@example.com", "EMPLOYEE", "u-1", null, List.of());
        assertThrows(BusinessException.class, () -> service.getEss(ctx));
    }

    @Test
    void unresolvedProfileReturnsNullProfileNotFabricatedSections() {
        EmployeeActorContext ctx = new EmployeeActorContext(
                "tenant-1", "asha@example.com", "EMPLOYEE", "u-1", "gone", List.of());
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("gone"), eq("tenant-1")))
                .thenReturn(Optional.empty());

        EssResponse response = service.getEss(ctx);

        assertNull(response.profile());
        assertNull(response.todayAttendance());
        assertTrue(response.balances().isEmpty());
    }
}
