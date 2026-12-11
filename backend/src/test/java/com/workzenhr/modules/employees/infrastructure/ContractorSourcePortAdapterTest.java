package com.workzenhr.modules.employees.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.platform.tenant.ContractorSourcePort;
import com.workzenhr.platform.tenant.ContractorSourcePort.ContractorSourceFacts;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Wave U3 adapter mapping: full identity/bank/statutory facts are copied
 * (trimmed-or-null) for the payroll from-employee create, and the lookup
 * is strictly tenant-scoped + live-only — a foreign-tenant, unknown or
 * soft-deleted employee (the repository query filters deleted rows) all
 * answer empty without distinguishing the cases.
 */
class ContractorSourcePortAdapterTest {

    private static final String TENANT = "tenant-1";

    private EmployeeRepository employeeRepository;
    private ContractorSourcePortAdapter adapter;

    @BeforeEach
    void setUp() {
        employeeRepository = mock(EmployeeRepository.class);
        adapter = new ContractorSourcePortAdapter(employeeRepository);
    }

    private static Employee employee() {
        Employee e = new Employee();
        e.setId("emp-1");
        e.setTenantId(TENANT);
        e.setEmployeeCode("EMP-0001");
        e.setFirstName(" Asha ");
        e.setLastName("Rao");
        e.setEmail(" asha@example.com ");
        e.setPhone("9812345678");
        e.setPan("ABCDE1234F");
        e.setUan("100200300400");
        e.setEsiNumber("ESI-7788");
        e.setBankAccountNumber("123456789012");
        e.setIfscCode("SBIN0123456");
        e.setBankName(" State Bank of India ");
        e.setDepartmentId("dept-ops");
        e.setDesignationId("des-consultant");
        e.setManagerId("emp-manager");
        e.setEmploymentType(" CONTRACT ");
        e.setEmploymentStatus("EXITED"); // exited-but-live: still fetchable by design
        e.setJoiningDate("2026-01-15");
        return e;
    }

    @Test
    void mapsFullFactsTrimmedIncludingSensitiveValues() {
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-1", TENANT))
                .thenReturn(Optional.of(employee()));

        Optional<ContractorSourceFacts> fetched = adapter.fetch(TENANT, "emp-1");

        ContractorSourceFacts facts = fetched.orElseThrow();
        assertEquals("Asha Rao", facts.fullName());
        assertEquals("asha@example.com", facts.email());
        assertEquals("9812345678", facts.phone());
        // Full sensitive values ride the internal port by design (port javadoc).
        assertEquals("ABCDE1234F", facts.pan());
        assertEquals("100200300400", facts.uan());
        assertEquals("ESI-7788", facts.esiNumber());
        assertEquals("123456789012", facts.bankAccountNumber());
        assertEquals("SBIN0123456", facts.ifscCode());
        assertEquals("State Bank of India", facts.bankName());
        assertEquals("dept-ops", facts.departmentId());
        assertEquals("des-consultant", facts.designationId());
        assertEquals("emp-manager", facts.managerId());
        assertEquals("CONTRACT", facts.employmentType());
        assertEquals("2026-01-15", facts.joiningDate());
    }

    @Test
    void blankColumnsBecomeNullFacts() {
        Employee blank = employee();
        blank.setPan(" ");
        blank.setBankAccountNumber(null);
        blank.setUan("");
        blank.setLastName(" ");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-1", TENANT))
                .thenReturn(Optional.of(blank));

        ContractorSourceFacts facts = adapter.fetch(TENANT, "emp-1").orElseThrow();

        assertEquals("Asha", facts.fullName());
        assertNull(facts.pan());
        assertNull(facts.bankAccountNumber());
        assertNull(facts.uan());
    }

    @Test
    void foreignTenantOrUnknownEmployeeIsEmptyViaTenantScopedLiveLookup() {
        // The repository query is (id, tenant, deletedAt IS NULL): a
        // foreign-tenant id and a soft-deleted row both miss -> empty.
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-1", "tenant-other"))
                .thenReturn(Optional.empty());
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-1", TENANT))
                .thenReturn(Optional.empty());

        assertTrue(adapter.fetch("tenant-other", "emp-1").isEmpty());
        assertTrue(adapter.fetch(TENANT, "emp-1").isEmpty());
        verify(employeeRepository).findByIdAndTenantIdAndDeletedAtIsNull("emp-1", "tenant-other");
        verify(employeeRepository).findByIdAndTenantIdAndDeletedAtIsNull("emp-1", TENANT);
    }

    @Test
    void blankTenantOrEmployeeIsEmptyWithoutTouchingTheRepository() {
        assertTrue(adapter.fetch(null, "emp-1").isEmpty());
        assertTrue(adapter.fetch(" ", "emp-1").isEmpty());
        assertTrue(adapter.fetch(TENANT, null).isEmpty());
        assertTrue(adapter.fetch(TENANT, " ").isEmpty());
        verify(employeeRepository, never()).findByIdAndTenantIdAndDeletedAtIsNull(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void idsAreTrimmedBeforeTheScopedLookup() {
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-1", TENANT))
                .thenReturn(Optional.of(employee()));

        Optional<ContractorSourceFacts> fetched = adapter.fetch(" " + TENANT + " ", " emp-1 ");

        assertTrue(fetched.isPresent());
        verify(employeeRepository).findByIdAndTenantIdAndDeletedAtIsNull("emp-1", TENANT);
    }
}
