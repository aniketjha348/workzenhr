package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.auth.domain.Session;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.SessionRepository;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.modules.employees.domain.Department;
import com.workzenhr.modules.employees.domain.Designation;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.domain.EmployeeEvent;
import com.workzenhr.platform.tenant.ExitEmployeeFacts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EmployeeExitPortAdapterTest {

    private EmployeeRepository employeeRepository;
    private EmployeeEventRepository eventRepository;
    private DepartmentRepository departmentRepository;
    private DesignationRepository designationRepository;
    private TenantUserRepository tenantUserRepository;
    private SessionRepository sessionRepository;
    private EmployeeExitPortAdapter adapter;

    @BeforeEach
    void setUp() {
        employeeRepository = mock(EmployeeRepository.class);
        eventRepository = mock(EmployeeEventRepository.class);
        departmentRepository = mock(DepartmentRepository.class);
        designationRepository = mock(DesignationRepository.class);
        tenantUserRepository = mock(TenantUserRepository.class);
        sessionRepository = mock(SessionRepository.class);
        adapter = new EmployeeExitPortAdapter(employeeRepository, eventRepository,
                departmentRepository, designationRepository, tenantUserRepository, sessionRepository);
        when(employeeRepository.save(any(Employee.class))).thenAnswer(inv -> inv.getArgument(0));
        when(tenantUserRepository.save(any(TenantUser.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static Employee employee(String status) {
        Employee e = new Employee();
        e.setId("emp-1");
        e.setTenantId("tenant-1");
        e.setEmployeeCode("EMP-0001");
        e.setFirstName("Asha");
        e.setLastName("Rao");
        e.setEmploymentStatus(status);
        e.setJoiningDate("2025-01-01");
        e.setProbationMonths(3);
        return e;
    }

    @Test
    void findEmployeeMapsNamesAndResolvesDepartmentDesignation() {
        Employee e = employee("ACTIVE");
        e.setDepartmentId("dept-1");
        e.setDesignationId("desig-1");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-1", "tenant-1"))
                .thenReturn(Optional.of(e));
        Department department = new Department();
        department.setId("dept-1");
        department.setName("Engineering");
        when(departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull("dept-1", "tenant-1"))
                .thenReturn(Optional.of(department));
        Designation designation = new Designation();
        designation.setId("desig-1");
        designation.setTitle("Engineer");
        when(designationRepository.findByIdAndTenantIdAndDeletedAtIsNull("desig-1", "tenant-1"))
                .thenReturn(Optional.of(designation));

        ExitEmployeeFacts facts = adapter.findEmployee("tenant-1", "emp-1").orElseThrow();

        assertEquals("Asha Rao", facts.employeeName());
        assertEquals("EMP-0001", facts.employeeCode());
        assertEquals("Engineering", facts.departmentName());
        assertEquals("Engineer", facts.designationTitle());
        assertEquals("2025-01-01", facts.joiningDate());
        assertEquals("PROBATION", facts.restoreStatus());
    }

    @Test
    void restoreStatusIsProbationWhenNeverConfirmed() {
        Employee e = employee("PROBATION");
        e.setConfirmedAt(null);
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-1", "tenant-1"))
                .thenReturn(Optional.of(e));

        ExitEmployeeFacts facts = adapter.findEmployee("tenant-1", "emp-1").orElseThrow();

        assertEquals("PROBATION", facts.restoreStatus());
    }

    @Test
    void foreignOrUnknownEmployeeIsEmpty() {
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-9", "tenant-1"))
                .thenReturn(Optional.empty());

        assertTrue(adapter.findEmployee("tenant-1", "emp-9").isEmpty());
        assertTrue(adapter.findEmployee("", "emp-9").isEmpty());
        assertTrue(adapter.findEmployee("tenant-1", null).isEmpty());
    }

    @Test
    void markNoticePeriodSetsStatusAndExitDate() {
        Employee e = employee("ACTIVE");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-1", "tenant-1"))
                .thenReturn(Optional.of(e));

        assertTrue(adapter.markNoticePeriod("tenant-1", "emp-1", "2026-07-31"));

        assertEquals("NOTICE_PERIOD", e.getEmploymentStatus());
        assertEquals("2026-07-31", e.getExitDate());
    }

    @Test
    void cancelRestoresStatusAndClearsExitDate() {
        Employee e = employee("NOTICE_PERIOD");
        e.setExitDate("2026-07-31");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-1", "tenant-1"))
                .thenReturn(Optional.of(e));

        assertTrue(adapter.restoreAfterCancel("tenant-1", "emp-1", "PROBATION"));

        assertEquals("PROBATION", e.getEmploymentStatus());
        assertNull(e.getExitDate());
    }

    @Test
    void markExitedDisablesTheLinkedLoginAndRevokesItsSessions() {
        Employee e = employee("NOTICE_PERIOD");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-1", "tenant-1"))
                .thenReturn(Optional.of(e));
        TenantUser login = new TenantUser();
        login.setId("user-1");
        login.setTenantId("tenant-1");
        login.setEmployeeId("emp-1");
        login.setStatus("ACTIVE");
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1"))
                .thenReturn(Optional.of(login));
        Session session = new Session();
        session.setId("sess-1");
        session.setTenantId("tenant-1");
        session.setUserId("user-1");
        when(sessionRepository.findByUserTypeAndUserIdAndRevokedAtIsNull("TENANT", "user-1"))
                .thenReturn(List.of(session));

        assertTrue(adapter.markExited("tenant-1", "emp-1", "2026-07-31"));

        assertEquals("EXITED", e.getEmploymentStatus());
        assertEquals("2026-07-31", e.getExitDate());
        assertEquals("DISABLED", login.getStatus());
        assertTrue(session.getRevokedAt() != null);
        verify(sessionRepository).saveAll(any());
    }

    @Test
    void markExitedWithNoLinkedLoginIsAnAuthNoOp() {
        Employee e = employee("NOTICE_PERIOD");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-1", "tenant-1"))
                .thenReturn(Optional.of(e));
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1")).thenReturn(Optional.empty());

        assertTrue(adapter.markExited("tenant-1", "emp-1", "2026-07-31"));

        verify(tenantUserRepository, never()).save(any());
        verify(sessionRepository, never()).saveAll(any());
    }

    @Test
    void markExitedNeverTouchesALoginFromAnotherTenant() {
        Employee e = employee("NOTICE_PERIOD");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-1", "tenant-1"))
                .thenReturn(Optional.of(e));
        TenantUser foreign = new TenantUser();
        foreign.setId("user-9");
        foreign.setTenantId("tenant-2");
        foreign.setEmployeeId("emp-1");
        foreign.setStatus("ACTIVE");
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1"))
                .thenReturn(Optional.of(foreign));

        adapter.markExited("tenant-1", "emp-1", "2026-07-31");

        assertEquals("ACTIVE", foreign.getStatus());
        verify(tenantUserRepository, never()).save(any());
    }

    @Test
    void appendEventWritesTheEmployeeTimelineRow() {
        adapter.appendEvent("tenant-1", "emp-1", "EXIT", "Exit initiated", "hr@example.com");

        ArgumentCaptor<EmployeeEvent> event = ArgumentCaptor.forClass(EmployeeEvent.class);
        verify(eventRepository).save(event.capture());
        assertEquals("tenant-1", event.getValue().getTenantId());
        assertEquals("emp-1", event.getValue().getEmployeeId());
        assertEquals("EXIT", event.getValue().getType());
        assertEquals("Exit initiated", event.getValue().getDetail());
        assertEquals("hr@example.com", event.getValue().getActorEmail());
    }
}
