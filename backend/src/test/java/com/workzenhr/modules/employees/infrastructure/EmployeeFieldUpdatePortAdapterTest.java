package com.workzenhr.modules.employees.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.employees.domain.Department;
import com.workzenhr.modules.employees.domain.Designation;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.domain.EmployeeEvent;
import com.workzenhr.modules.employees.domain.EmployeeHistory;
import com.workzenhr.modules.employees.domain.OfficeLocation;
import com.workzenhr.platform.tenant.EmployeeFieldUpdatePort;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Repository-direct adapter: mirrors patchEmployee's reference rules,
 * effective-dated history and PROMOTION event for the four org fields,
 * without fabricating an actor context (see the adapter javadoc).
 */
class EmployeeFieldUpdatePortAdapterTest {

    private static final String TENANT = "tenant-1";

    private EmployeeRepository employeeRepository;
    private DepartmentRepository departmentRepository;
    private DesignationRepository designationRepository;
    private OfficeLocationRepository officeLocationRepository;
    private EmployeeHistoryRepository historyRepository;
    private EmployeeEventRepository eventRepository;
    private EmployeeFieldUpdatePortAdapter adapter;

    @BeforeEach
    void setUp() {
        employeeRepository = mock(EmployeeRepository.class);
        departmentRepository = mock(DepartmentRepository.class);
        designationRepository = mock(DesignationRepository.class);
        officeLocationRepository = mock(OfficeLocationRepository.class);
        historyRepository = mock(EmployeeHistoryRepository.class);
        eventRepository = mock(EmployeeEventRepository.class);
        adapter = new EmployeeFieldUpdatePortAdapter(employeeRepository, departmentRepository,
                designationRepository, officeLocationRepository, historyRepository, eventRepository);
        when(employeeRepository.save(any(Employee.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static Employee employee(String id) {
        Employee e = new Employee();
        e.setId(id);
        e.setTenantId(TENANT);
        e.setEmployeeCode("EMP-0001");
        e.setFirstName("Asha");
        e.setLastName("Rao");
        e.setEmploymentStatus("ACTIVE");
        e.setJoiningDate("2026-01-05");
        return e;
    }

    private static Department department(String id, String name) {
        Department d = new Department();
        d.setId(id);
        d.setTenantId(TENANT);
        d.setName(name);
        return d;
    }

    private static Designation designation(String id, String title) {
        Designation d = new Designation();
        d.setId(id);
        d.setTenantId(TENANT);
        d.setTitle(title);
        return d;
    }

    private void givenEmployee(Employee e) {
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(e.getId(), TENANT))
                .thenReturn(Optional.of(e));
    }

    @Test
    void departmentUpdateWritesHistoryAndPromotionEventWithSystemActor() {
        Employee e = employee("emp-1");
        e.setDepartmentId("dept-old");
        givenEmployee(e);
        when(departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull("dept-old", TENANT))
                .thenReturn(Optional.of(department("dept-old", "Ops")));
        when(departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull("dept-new", TENANT))
                .thenReturn(Optional.of(department("dept-new", "Engineering")));

        EmployeeFieldUpdatePort.UpdateResult result = adapter.updateField(
                TENANT, "emp-1", "departmentId", "dept-new", null);

        assertTrue(result.success());
        assertEquals("dept-new", e.getDepartmentId());
        ArgumentCaptor<EmployeeHistory> history = ArgumentCaptor.forClass(EmployeeHistory.class);
        verify(historyRepository).save(history.capture());
        assertEquals(TENANT, history.getValue().getTenantId());
        assertEquals("emp-1", history.getValue().getEmployeeId());
        assertEquals("departmentId", history.getValue().getFieldName());
        assertEquals("dept-old", history.getValue().getOldValue());
        assertEquals("dept-new", history.getValue().getNewValue());
        assertEquals(LocalDate.now(ZoneOffset.UTC), history.getValue().getEffectiveFrom());
        assertEquals(EmployeeFieldUpdatePortAdapter.SYSTEM_ACTOR, history.getValue().getChangedBy());

        ArgumentCaptor<EmployeeEvent> event = ArgumentCaptor.forClass(EmployeeEvent.class);
        verify(eventRepository).save(event.capture());
        assertEquals("PROMOTION", event.getValue().getType());
        assertEquals("Department Ops -> Engineering", event.getValue().getDetail());
        assertEquals(EmployeeFieldUpdatePortAdapter.SYSTEM_ACTOR, event.getValue().getActorEmail());
    }

    @Test
    void explicitActorEmailIsRecordedVerbatim() {
        Employee e = employee("emp-1");
        e.setDesignationId("desig-old");
        givenEmployee(e);
        when(designationRepository.findByIdAndTenantIdAndDeletedAtIsNull("desig-old", TENANT))
                .thenReturn(Optional.of(designation("desig-old", "Analyst")));
        when(designationRepository.findByIdAndTenantIdAndDeletedAtIsNull("desig-new", TENANT))
                .thenReturn(Optional.of(designation("desig-new", "Senior Analyst")));

        EmployeeFieldUpdatePort.UpdateResult result = adapter.updateField(
                TENANT, "emp-1", "designationId", "desig-new", "  hr@example.com ");

        assertTrue(result.success());
        ArgumentCaptor<EmployeeHistory> history = ArgumentCaptor.forClass(EmployeeHistory.class);
        verify(historyRepository).save(history.capture());
        assertEquals("hr@example.com", history.getValue().getChangedBy());
        verify(eventRepository).save(any(EmployeeEvent.class));
    }

    @Test
    void locationUpdateWritesHistoryButNoEventMirroringPatch() {
        Employee e = employee("emp-1");
        e.setLocationId("loc-old");
        givenEmployee(e);
        OfficeLocation loc = new OfficeLocation();
        loc.setId("loc-new");
        loc.setTenantId(TENANT);
        when(officeLocationRepository.findByIdAndTenantIdAndDeletedAtIsNull("loc-new", TENANT))
                .thenReturn(Optional.of(loc));

        EmployeeFieldUpdatePort.UpdateResult result = adapter.updateField(
                TENANT, "emp-1", "locationId", "loc-new", null);

        assertTrue(result.success());
        assertEquals("loc-new", e.getLocationId());
        verify(historyRepository, times(1)).save(any(EmployeeHistory.class));
        verify(eventRepository, never()).save(any());
    }

    @Test
    void managerUpdateWithValidManagerSucceeds() {
        Employee e = employee("emp-1");
        Employee manager = employee("emp-mgr");
        manager.setFirstName("Meera");
        manager.setLastName("Nair");
        givenEmployee(e);
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-mgr", TENANT))
                .thenReturn(Optional.of(manager));
        when(employeeRepository.findByTenantIdAndDeletedAtIsNullOrderByFirstNameAscLastNameAsc(TENANT))
                .thenReturn(List.of(e, manager));

        EmployeeFieldUpdatePort.UpdateResult result = adapter.updateField(
                TENANT, "emp-1", "managerId", "emp-mgr", null);

        assertTrue(result.success());
        assertEquals("emp-mgr", e.getManagerId());
        ArgumentCaptor<EmployeeEvent> event = ArgumentCaptor.forClass(EmployeeEvent.class);
        verify(eventRepository).save(event.capture());
        assertEquals("Manager - -> Meera Nair", event.getValue().getDetail());
    }

    @Test
    void unknownFieldIsRejectedWithoutAnyWrites() {
        EmployeeFieldUpdatePort.UpdateResult result = adapter.updateField(
                TENANT, "emp-1", "salaryMonthly", "999", null);

        assertFalse(result.success());
        verify(employeeRepository, never()).save(any());
        verify(historyRepository, never()).save(any());
        verify(eventRepository, never()).save(any());
    }

    @Test
    void blankValueIsRejectedClearingIsNotSupported() {
        EmployeeFieldUpdatePort.UpdateResult result = adapter.updateField(
                TENANT, "emp-1", "departmentId", "  ", null);

        assertFalse(result.success());
        assertTrue(result.detail().contains("clearing"), result.detail());
        verify(employeeRepository, never()).save(any());
    }

    @Test
    void unknownEmployeeAndUnknownReferenceAreRejectedWithoutWrites() {
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-x", TENANT))
                .thenReturn(Optional.empty());
        assertFalse(adapter.updateField(TENANT, "emp-x", "departmentId", "dept-1", null).success());

        Employee e = employee("emp-1");
        givenEmployee(e);
        when(departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull("dept-x", TENANT))
                .thenReturn(Optional.empty());
        EmployeeFieldUpdatePort.UpdateResult rejected = adapter.updateField(
                TENANT, "emp-1", "departmentId", "dept-x", null);

        assertFalse(rejected.success());
        assertEquals("department not found", rejected.detail());
        assertNull(e.getDepartmentId());
        verify(employeeRepository, never()).save(any());
        verify(historyRepository, never()).save(any());
    }

    @Test
    void employeeCannotReportToThemself() {
        Employee e = employee("emp-1");
        givenEmployee(e);

        EmployeeFieldUpdatePort.UpdateResult result = adapter.updateField(
                TENANT, "emp-1", "managerId", "emp-1", null);

        assertFalse(result.success());
        verify(employeeRepository, never()).save(any());
    }

    @Test
    void managerCycleIsRejected() {
        Employee e = employee("emp-1");
        Employee subordinate = employee("emp-2"); // reports to emp-1
        subordinate.setManagerId("emp-1");
        givenEmployee(e);
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-2", TENANT))
                .thenReturn(Optional.of(subordinate));
        when(employeeRepository.findByTenantIdAndDeletedAtIsNullOrderByFirstNameAscLastNameAsc(TENANT))
                .thenReturn(List.of(e, subordinate));

        EmployeeFieldUpdatePort.UpdateResult result = adapter.updateField(
                TENANT, "emp-1", "managerId", "emp-2", null);

        assertFalse(result.success());
        assertTrue(result.detail().contains("circular"), result.detail());
        assertNull(e.getManagerId());
        verify(historyRepository, never()).save(any());
    }

    @Test
    void unchangedValueIsSuccessfulNoOpWithoutHistoryOrEvent() {
        Employee e = employee("emp-1");
        e.setDepartmentId("dept-1");
        givenEmployee(e);

        EmployeeFieldUpdatePort.UpdateResult result = adapter.updateField(
                TENANT, "emp-1", "departmentId", "dept-1", null);

        assertTrue(result.success());
        verify(employeeRepository, never()).save(any());
        verify(historyRepository, never()).save(any());
        verify(eventRepository, never()).save(any());
    }

    @Test
    void foreignTenantEmployeeIsNotFound() {
        Employee foreign = employee("emp-1");
        foreign.setTenantId("tenant-2");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-1", TENANT))
                .thenReturn(Optional.of(foreign));

        EmployeeFieldUpdatePort.UpdateResult result = adapter.updateField(
                TENANT, "emp-1", "departmentId", "dept-1", null);

        assertFalse(result.success());
        verify(employeeRepository, never()).save(any());
    }
}
