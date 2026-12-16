package com.workzenhr.modules.employees.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.platform.tenant.EmployeePayrollProfilePort;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Wave S4 adapter mapping: {@code employmentType} is exposed trimmed-or-null
 * for EMPLOYEE_TYPE pay-group resolution; the Wave BK presence facts and the
 * W1 identity fields keep mapping as before. Tenant-scoped batch lookup;
 * blank tenant / null ids never touch the repository.
 */
class EmployeePayrollProfilePortAdapterTest {

    private static final String TENANT = "tenant-1";

    private EmployeeRepository employeeRepository;
    private EmployeePayrollProfilePortAdapter adapter;

    @BeforeEach
    void setUp() {
        employeeRepository = mock(EmployeeRepository.class);
        adapter = new EmployeePayrollProfilePortAdapter(employeeRepository);
    }

    private static Employee employee(String id, String employmentType) {
        Employee e = new Employee();
        e.setId(id);
        e.setTenantId(TENANT);
        e.setEmployeeCode("CODE-" + id);
        e.setFirstName("Asha");
        e.setLastName("Rao");
        e.setState("MH");
        e.setWorkLocation("Pune");
        e.setBankAccountNumber("123456789");
        e.setIfscCode("SBIN0001234");
        e.setPan("ABCDE1234F");
        e.setEmploymentType(employmentType);
        return e;
    }

    @Test
    void mapsTrimmedEmploymentTypeAlongsidePresenceAndIdentityFacts() {
        when(employeeRepository.findByIdInAndTenantIdAndDeletedAtIsNull(any(), anyString()))
                .thenReturn(List.of(employee("emp-1", " CONTRACT ")));

        Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles =
                adapter.profilesById(TENANT, List.of("emp-1"));

        EmployeePayrollProfilePort.EmployeePayrollProfile profile = profiles.get("emp-1");
        assertEquals("CONTRACT", profile.employmentType());
        assertEquals("CODE-emp-1", profile.employeeCode());
        assertEquals("Asha Rao", profile.fullName());
        assertTrue(profile.bankAccountPresent());
        assertTrue(profile.ifscPresent());
        assertTrue(profile.panPresent());
        verify(employeeRepository).findByIdInAndTenantIdAndDeletedAtIsNull(any(), anyString());
    }

    @Test
    void blankOrNullEmploymentTypeStaysNullUnknown() {
        Employee blank = employee("emp-1", " ");
        blank.setBankAccountNumber(" ");
        Employee absent = employee("emp-2", null);
        when(employeeRepository.findByIdInAndTenantIdAndDeletedAtIsNull(any(), anyString()))
                .thenReturn(List.of(blank, absent));

        Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles =
                adapter.profilesById(TENANT, List.of("emp-1", "emp-2"));

        assertNull(profiles.get("emp-1").employmentType());
        assertFalse(profiles.get("emp-1").bankAccountPresent());
        assertNull(profiles.get("emp-2").employmentType());
    }

    @Test
    void mapsJoiningDateToIsoStringAndBlankStaysNull() {
        // Task 10 (H2): joiningDate exposed as ISO yyyy-MM-dd (or null) for
        // first-payslip TDS annualisation; blank/absent stays null (fallback).
        Employee joined = employee("emp-1", "FULL_TIME");
        joined.setJoiningDate("2027-02-01");
        Employee blank = employee("emp-2", "FULL_TIME");
        blank.setJoiningDate(" ");
        Employee absent = employee("emp-3", "FULL_TIME");
        absent.setJoiningDate(null);
        Employee garbage = employee("emp-4", "FULL_TIME");
        garbage.setJoiningDate("2027-02-01garbage");
        when(employeeRepository.findByIdInAndTenantIdAndDeletedAtIsNull(any(), anyString()))
                .thenReturn(List.of(joined, blank, absent, garbage));

        Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles =
                adapter.profilesById(TENANT, List.of("emp-1", "emp-2", "emp-3", "emp-4"));

        assertEquals("2027-02-01", profiles.get("emp-1").joiningDate());
        assertNull(profiles.get("emp-2").joiningDate());
        assertNull(profiles.get("emp-3").joiningDate());
        // Fix round 1 (strict parse, M3): trailing garbage is rejected to null,
        // never silently truncated to the date part.
        assertNull(profiles.get("emp-4").joiningDate());
    }

    @Test
    void blankTenantOrNullIdsIsEmptyWithoutTouchingTheRepository() {
        assertTrue(adapter.profilesById(null, List.of("emp-1")).isEmpty());
        assertTrue(adapter.profilesById(" ", List.of("emp-1")).isEmpty());
        assertTrue(adapter.profilesById(TENANT, null).isEmpty());
        verify(employeeRepository, never()).findByIdInAndTenantIdAndDeletedAtIsNull(any(), anyString());
    }
}
