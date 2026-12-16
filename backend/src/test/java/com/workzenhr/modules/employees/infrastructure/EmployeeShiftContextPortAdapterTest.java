package com.workzenhr.modules.employees.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.platform.tenant.EmployeeShiftContextPort.EmployeeShiftContext;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Adapter mapping (W3): employee row -&gt; shift-resolution context. Tenant-scoped
 * via the deleted-at-is-null lookup; {@code teamIds} is honestly empty (the
 * model has no employee-to-team membership — see the port doc); the free-text
 * {@code workLocation} must never leak into {@code locationId}.
 */
class EmployeeShiftContextPortAdapterTest {

    private static final String TENANT = "tenant-1";

    private EmployeeRepository employeeRepository;
    private EmployeeShiftContextPortAdapter adapter;

    @BeforeEach
    void setUp() {
        employeeRepository = mock(EmployeeRepository.class);
        adapter = new EmployeeShiftContextPortAdapter(employeeRepository);
    }

    private static Employee employee() {
        Employee e = new Employee();
        e.setId("emp-1");
        e.setTenantId(TENANT);
        e.setEmployeeCode("EMP-0001");
        e.setFirstName("Asha");
        e.setLastName("Rao");
        e.setDepartmentId("dept-1");
        e.setDesignationId("des-1");
        e.setLocationId("loc-1");
        e.setWorkLocation("Bengaluru HQ");
        e.setShiftId("shift-legacy");
        e.setJoiningDate("2025-01-01");
        return e;
    }

    @Test
    void mapsEmployeeOrgFactsAndLegacyShiftWithEmptyTeams() {
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-1", TENANT))
                .thenReturn(Optional.of(employee()));

        Optional<EmployeeShiftContext> fetched = adapter.fetch(TENANT, "emp-1");

        assertTrue(fetched.isPresent());
        EmployeeShiftContext facts = fetched.get();
        assertEquals("emp-1", facts.employeeId());
        assertEquals("dept-1", facts.departmentId());
        assertEquals(List.of(), facts.teamIds());
        // locationId is the OfficeLocation FK, never the free-text workLocation.
        assertEquals("loc-1", facts.locationId());
        assertEquals("des-1", facts.designationId());
        assertEquals("shift-legacy", facts.legacyShiftId());
        verify(employeeRepository).findByIdAndTenantIdAndDeletedAtIsNull("emp-1", TENANT);
    }

    @Test
    void unsetOrgFactsStayNullSoTheirTiersAreSkipped() {
        Employee e = employee();
        e.setDepartmentId(null);
        e.setDesignationId(null);
        e.setLocationId(null);
        e.setShiftId(null);
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-1", TENANT))
                .thenReturn(Optional.of(e));

        EmployeeShiftContext facts = adapter.fetch(TENANT, "emp-1").orElseThrow();

        assertNull(facts.departmentId());
        assertNull(facts.locationId());
        assertNull(facts.designationId());
        assertNull(facts.legacyShiftId());
        assertEquals(List.of(), facts.teamIds());
    }

    @Test
    void missingEmployeeIsEmpty() {
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-9", TENANT))
                .thenReturn(Optional.empty());

        assertTrue(adapter.fetch(TENANT, "emp-9").isEmpty());
    }

    @Test
    void foreignTenantEmployeeIsEmptyAndQueriedTenantScoped() {
        // The tenant-scoped lookup does not see another tenant's employee.
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-1", "tenant-2"))
                .thenReturn(Optional.empty());

        assertTrue(adapter.fetch("tenant-2", "emp-1").isEmpty());
        verify(employeeRepository).findByIdAndTenantIdAndDeletedAtIsNull("emp-1", "tenant-2");
    }

    @Test
    void blankTenantOrEmployeeIsEmptyWithoutTouchingTheRepository() {
        assertTrue(adapter.fetch(null, "emp-1").isEmpty());
        assertTrue(adapter.fetch("", "emp-1").isEmpty());
        assertTrue(adapter.fetch(TENANT, null).isEmpty());
        assertTrue(adapter.fetch(TENANT, " ").isEmpty());
        verify(employeeRepository, never()).findByIdAndTenantIdAndDeletedAtIsNull(
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void exitedEmployeeStillHasContextForHistoricalResolution() {
        Employee e = employee();
        e.setEmploymentStatus("EXITED");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-1", TENANT))
                .thenReturn(Optional.of(e));

        Optional<EmployeeShiftContext> fetched = adapter.fetch(TENANT, "emp-1");

        assertTrue(fetched.isPresent());
        assertEquals("dept-1", fetched.get().departmentId());
    }
}
