package com.workzenhr.modules.employees.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.employees.domain.Department;
import com.workzenhr.modules.employees.domain.Designation;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Batch profile lookups for {@link EmployeeProfilePortAdapter}: names, codes,
 * designation/department/manager resolution, tenant scoping and soft-delete
 * exclusion — the data the documents/letters, leave, expenses and attendance
 * modules render.
 */
class EmployeeProfilePortAdapterTest {

    private EmployeeRepository employeeRepository;
    private DepartmentRepository departmentRepository;
    private DesignationRepository designationRepository;
    private EmployeeProfilePortAdapter adapter;

    @BeforeEach
    void setUp() {
        employeeRepository = mock(EmployeeRepository.class);
        departmentRepository = mock(DepartmentRepository.class);
        designationRepository = mock(DesignationRepository.class);
        adapter = new EmployeeProfilePortAdapter(employeeRepository, departmentRepository, designationRepository);
    }

    private static Employee employee(String id, String first, String last, String code) {
        Employee e = new Employee();
        e.setId(id);
        e.setTenantId("tenant-1");
        e.setFirstName(first);
        e.setLastName(last);
        e.setEmployeeCode(code);
        e.setJoiningDate("2024-04-01");
        e.setEmploymentStatus("ACTIVE");
        return e;
    }

    private static Department department(String id, String tenantId, Instant deletedAt) {
        Department d = new Department();
        d.setId(id);
        d.setTenantId(tenantId);
        d.setName("Engineering");
        d.setDeletedAt(deletedAt);
        return d;
    }

    private static Designation designation(String id, String tenantId, String title, Instant deletedAt) {
        Designation d = new Designation();
        d.setId(id);
        d.setTenantId(tenantId);
        d.setTitle(title);
        d.setDeletedAt(deletedAt);
        return d;
    }

    @Test
    void profilesResolveDepartmentDesignationManagerAndSalaryInBatch() {
        Employee asha = employee("emp-1", "Asha", "Rao", "E-101");
        asha.setDepartmentId("dept-1");
        asha.setDesignationId("des-1");
        asha.setManagerId("mgr-1");
        asha.setSalaryMonthly(new BigDecimal("85000.00"));
        asha.setEmail("asha@acme.test");
        Employee vikram = employee("mgr-1", "Vikram", "Shah", "E-100");

        when(employeeRepository.findByIdInAndTenantIdAndDeletedAtIsNull(any(), eq("tenant-1")))
                .thenReturn(List.of(asha, vikram));
        when(departmentRepository.findAllById(any())).thenReturn(List.of(department("dept-1", "tenant-1", null)));
        when(designationRepository.findAllById(any()))
                .thenReturn(List.of(designation("des-1", "tenant-1", "Senior Engineer", null)));

        Map<String, EmployeeProfile> profiles = adapter.profilesById("tenant-1", Set.of("emp-1"));

        EmployeeProfile profile = profiles.get("emp-1");
        assertEquals("Asha Rao", profile.displayName());
        assertEquals("E-101", profile.employeeCode());
        assertEquals("asha@acme.test", profile.email());
        assertEquals("Senior Engineer", profile.designation());
        assertEquals("Engineering", profile.departmentName());
        assertEquals("Vikram Shah", profile.managerName());
        assertEquals("2024-04-01", profile.joiningDate());
        assertEquals(new BigDecimal("85000.00"), profile.salaryMonthly());
        assertEquals("ACTIVE", profile.employmentStatus());
        assertNull(profile.exitDate());
    }

    @Test
    void deletedDepartmentAndDesignationOfAnotherTenantAreNotUsed() {
        Employee asha = employee("emp-1", "Asha", "Rao", "E-101");
        asha.setDepartmentId("dept-1");
        asha.setDesignationId("des-1");
        when(employeeRepository.findByIdInAndTenantIdAndDeletedAtIsNull(any(), eq("tenant-1")))
                .thenReturn(List.of(asha));
        when(departmentRepository.findAllById(any()))
                .thenReturn(List.of(department("dept-1", "tenant-1", Instant.now())));
        when(designationRepository.findAllById(any()))
                .thenReturn(List.of(designation("des-1", "tenant-other", "Senior Engineer", null)));

        EmployeeProfile profile = adapter.profileById("tenant-1", "emp-1").orElseThrow();

        assertNull(profile.departmentName());
        assertNull(profile.designation());
        assertEquals("Asha Rao", profile.displayName());
    }

    @Test
    void blankTenantOrUnknownEmployeeIsEmpty() {
        assertTrue(adapter.profileById(" ", "emp-1").isEmpty());
        assertTrue(adapter.profileById("tenant-1", null).isEmpty());
        when(employeeRepository.findByIdInAndTenantIdAndDeletedAtIsNull(any(), eq("tenant-1")))
                .thenReturn(List.of());
        assertTrue(adapter.profilesById("tenant-1", List.of("missing")).isEmpty());
        assertTrue(adapter.profilesById(null, List.of("emp-1")).isEmpty());
        assertEquals(Optional.empty(), adapter.profileById("tenant-1", "missing"));
    }
}
