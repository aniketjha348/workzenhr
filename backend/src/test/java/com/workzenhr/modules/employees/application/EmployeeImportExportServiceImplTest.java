package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.employees.domain.Department;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.infrastructure.DepartmentRepository;
import com.workzenhr.modules.employees.infrastructure.DesignationRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeEventRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit tests (Mockito, no Spring/DB) for {@link EmployeeImportExportServiceImpl}. */
class EmployeeImportExportServiceImplTest {

    private EmployeeRepository employeeRepository;
    private DepartmentRepository departmentRepository;
    private DesignationRepository designationRepository;
    private EmployeeImportExportServiceImpl service;

    private static final EmployeeActorContext CTX = new EmployeeActorContext(
            "tenant-1", "hr@example.com", "HR_ADMIN", "user-1", null,
            List.of("employees:read_salary"));
    private static final EmployeeActorContext CTX_NO_SALARY = new EmployeeActorContext(
            "tenant-1", "hr@example.com", "HR_ADMIN", "user-1", null, List.of());

    @BeforeEach
    void setUp() {
        employeeRepository = mock(EmployeeRepository.class);
        departmentRepository = mock(DepartmentRepository.class);
        designationRepository = mock(DesignationRepository.class);
        service = new EmployeeImportExportServiceImpl(employeeRepository, departmentRepository,
                designationRepository, mock(EmployeeEventRepository.class));
    }

    @Test
    void exportEscapesCommasQuotesAndFormulaCells() {
        Employee e = new Employee();
        e.setId("emp-1");
        e.setTenantId("tenant-1");
        e.setEmployeeCode("EMP-0001");
        e.setFirstName("=Formula");
        e.setLastName("Doe, \"JD\"");
        e.setEmail("doe@example.com");
        e.setPhone(null);
        e.setEmploymentType("FULL_TIME");
        e.setEmploymentStatus("ACTIVE");
        e.setJoiningDate("2026-01-05");
        e.setSalaryMonthly(new BigDecimal("50000.00"));
        when(employeeRepository.findDirectory(eq("tenant-1"), any(), any(), any(), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(e)));

        String csv = service.exportEmployeesCsv(CTX, new EmployeeExportFilters(null, null, null, null));

        String[] lines = csv.split("\r\n");
        assertEquals("Code,First name,Last name,Email,Phone,Department,Designation,Manager,Type,Status,Joining date,Monthly salary",
                lines[0]);
        assertTrue(lines[1].contains("'=Formula"), "formula-injection neutralization: " + lines[1]);
        assertTrue(lines[1].contains("\"Doe, \"\"JD\"\"\""), "comma/quote escaping: " + lines[1]);
        assertTrue(lines[1].endsWith("50000.00"), "salary column with permission: " + lines[1]);
    }

    @Test
    void exportOmitsSalaryColumnWithoutPermission() {
        Employee e = new Employee();
        e.setId("emp-1");
        e.setTenantId("tenant-1");
        e.setEmployeeCode("EMP-0001");
        e.setFirstName("Asha");
        e.setLastName("Rao");
        e.setEmploymentType("FULL_TIME");
        e.setEmploymentStatus("ACTIVE");
        e.setJoiningDate("2026-01-05");
        e.setSalaryMonthly(new BigDecimal("50000.00"));
        when(employeeRepository.findDirectory(eq("tenant-1"), any(), any(), any(), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(e)));

        String csv = service.exportEmployeesCsv(CTX_NO_SALARY, new EmployeeExportFilters(null, null, null, null));

        assertTrue(!csv.contains("Monthly salary"), csv);
        assertTrue(!csv.contains("50000"), csv);
    }

    @Test
    void importCollectsRowErrorsAndSavesValidRows() {
        Department dept = new Department();
        dept.setId("dept-1");
        dept.setTenantId("tenant-1");
        dept.setName("Engineering");
        when(departmentRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(eq("tenant-1")))
                .thenReturn(List.of(dept));
        when(designationRepository.findByTenantIdAndDeletedAtIsNullOrderByTitleAsc(eq("tenant-1")))
                .thenReturn(List.of());
        when(employeeRepository.findAllEmailsByTenantId(eq("tenant-1")))
                .thenReturn(List.of("taken@example.com"));
        when(employeeRepository.findAllEmployeeCodesByTenantId(eq("tenant-1")))
                .thenReturn(List.of("EMP-0003"));

        AtomicInteger seq = new AtomicInteger();
        when(employeeRepository.save(any(Employee.class))).thenAnswer(invocation -> {
            Employee emp = invocation.getArgument(0);
            emp.setId("emp-" + seq.incrementAndGet());
            return emp;
        });

        String csv = String.join("\n",
                "FirstName,LastName,Email,JoiningDate,Department,EmploymentType",
                "Asha,Rao,asha@example.com,2026-01-05,Engineering,FULL_TIME",
                ",NoFirst,,2026-01-05,,",
                "Dup,Email,taken@example.com,2026-01-05,,",
                "Bad,Date,bad@example.com,2026-02-30,,",
                "Bad,Dept,bad2@example.com,2026-01-05,Nope,FULL_TIME",
                "Bee,Second,bee@example.com,2026-02-01,Engineering,CONTRACT");

        ImportResultResponse result = service.importEmployees(CTX, csv);

        assertEquals(2, result.created());
        assertEquals(4, result.failed().size());
        assertEquals(3, result.failed().get(0).row());
        assertEquals(4, result.failed().get(1).row());
        assertEquals(5, result.failed().get(2).row());
        assertEquals(6, result.failed().get(3).row());
        assertTrue(result.failed().get(1).error().contains("Duplicate email"));

        ArgumentCaptor<Employee> captor = ArgumentCaptor.forClass(Employee.class);
        verify(employeeRepository, times(2)).save(captor.capture());
        List<Employee> saved = new ArrayList<>(captor.getAllValues());
        assertEquals("tenant-1", saved.get(0).getTenantId());
        assertEquals("EMP-0004", saved.get(0).getEmployeeCode());
        assertEquals("dept-1", saved.get(0).getDepartmentId());
        assertEquals("EMP-0005", saved.get(1).getEmployeeCode());
        assertEquals("CONTRACT", saved.get(1).getEmploymentType());
    }

    @Test
    void importMissingRequiredHeaderThrows() {
        String csv = "Email,JoiningDate\nx@example.com,2026-01-05";
        assertThrows(BusinessException.class, () -> service.importEmployees(CTX, csv));
    }

    @Test
    void importEmptyCsvThrows() {
        assertThrows(BusinessException.class, () -> service.importEmployees(CTX, "  \n"));
    }
}
