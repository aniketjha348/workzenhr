package com.workzenhr.modules.employees.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.platform.tenant.OwnerEmployeePort;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Owner employee provisioning during signup: valid master data, EMP-n code
 * generation, name split, idempotent email replay, input guards.
 */
class OwnerEmployeePortAdapterTest {

    private EmployeeRepository employeeRepository;
    private OwnerEmployeePortAdapter adapter;

    @BeforeEach
    void setUp() {
        employeeRepository = mock(EmployeeRepository.class);
        adapter = new OwnerEmployeePortAdapter(employeeRepository);
        when(employeeRepository.findAllEmployeeCodesByTenantId("t1")).thenReturn(List.of());
        when(employeeRepository.save(any(Employee.class))).thenAnswer(invocation -> {
            Employee employee = invocation.getArgument(0);
            employee.setId("emp-1");
            return employee;
        });
    }

    @Test
    void createsActiveOwnerWithGeneratedCodeAndSplitName() {
        OwnerEmployeePort.OwnerEmployeeFacts facts = adapter.provisionOwner(
                "t1", " Owner@Acme.Test ", "Asha Verma", "2026-12-12");

        assertEquals("emp-1", facts.employeeId());
        assertEquals("EMP-0001", facts.employeeCode());
        assertEquals("Asha Verma", facts.displayName());

        ArgumentCaptor<Employee> captor = ArgumentCaptor.forClass(Employee.class);
        verify(employeeRepository).save(captor.capture());
        Employee saved = captor.getValue();
        assertEquals("t1", saved.getTenantId());
        assertEquals("Asha", saved.getFirstName());
        assertEquals("Verma", saved.getLastName());
        assertEquals("owner@acme.test", saved.getEmail());
        assertEquals("2026-12-12", saved.getJoiningDate());
        assertEquals("ACTIVE", saved.getEmploymentStatus());
        assertEquals("FULL_TIME", saved.getEmploymentType());
        assertEquals(Boolean.TRUE, saved.getEpsEligible());
        assertEquals(Boolean.FALSE, saved.getPfExempt());
        assertEquals("India", saved.getCountry());
    }

    @Test
    void continuesTheEmpSequenceAndDefaultsJoiningDate() {
        when(employeeRepository.findAllEmployeeCodesByTenantId("t1"))
                .thenReturn(List.of("EMP-0007", "EMP-0003"));

        OwnerEmployeePort.OwnerEmployeeFacts facts = adapter.provisionOwner(
                "t1", "owner@acme.test", "Asha", null);

        assertEquals("EMP-0008", facts.employeeCode());
        ArgumentCaptor<Employee> captor = ArgumentCaptor.forClass(Employee.class);
        verify(employeeRepository).save(captor.capture());
        assertEquals(LocalDate.now().toString(), captor.getValue().getJoiningDate());
        assertEquals("", captor.getValue().getLastName());
    }

    @Test
    void existingLiveEmployeeIsReturnedInsteadOfDuplicated() {
        Employee existing = new Employee();
        existing.setId("emp-existing");
        existing.setEmployeeCode("EMP-0004");
        existing.setFirstName("Asha");
        existing.setLastName("Verma");
        when(employeeRepository.findByTenantIdAndEmailIgnoreCaseAndDeletedAtIsNull(
                "t1", "owner@acme.test")).thenReturn(Optional.of(existing));

        OwnerEmployeePort.OwnerEmployeeFacts facts = adapter.provisionOwner(
                "t1", "owner@acme.test", "Asha Verma", null);

        assertEquals("emp-existing", facts.employeeId());
        assertEquals("EMP-0004", facts.employeeCode());
        assertEquals("Asha Verma", facts.displayName());
        verify(employeeRepository, never()).save(any());
    }

    @Test
    void blankTenantOrEmailIsRejected() {
        BusinessException failure = assertThrows(BusinessException.class,
                () -> adapter.provisionOwner(" ", "owner@acme.test", "Asha", null));
        assertEquals(400, failure.status());

        BusinessException noEmail = assertThrows(BusinessException.class,
                () -> adapter.provisionOwner("t1", null, "Asha", null));
        assertEquals(400, noEmail.status());
        verify(employeeRepository, never()).save(any());
    }
}
