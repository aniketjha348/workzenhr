package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.application.PasswordHasher;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.modules.employees.domain.Department;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.domain.CustomFieldDef;
import com.workzenhr.modules.employees.domain.CustomFieldValue;
import com.workzenhr.modules.employees.domain.EmployeeEvent;
import com.workzenhr.modules.employees.domain.EmployeeHistory;
import com.workzenhr.modules.employees.domain.OfficeLocation;
import com.workzenhr.modules.employees.infrastructure.DepartmentRepository;
import com.workzenhr.modules.employees.infrastructure.DesignationRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeEventRepository;
import com.workzenhr.modules.employees.infrastructure.CustomFieldDefRepository;
import com.workzenhr.modules.employees.infrastructure.CustomFieldValueRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeHistoryRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import com.workzenhr.modules.employees.infrastructure.OfficeLocationRepository;
import com.workzenhr.platform.tenant.EmployeeDocumentHistoryPort;
import com.workzenhr.platform.tenant.EmployeeSalaryHistoryPort;
import com.workzenhr.platform.tenant.EssLeaveBalanceData;
import com.workzenhr.platform.tenant.EssLeavePort;
import com.workzenhr.platform.tenant.TenantSeatUsagePort;
import com.workzenhr.platform.tenant.WorkflowTriggerPort;
import org.springframework.beans.factory.ObjectProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit tests (Mockito, no Spring/DB) for {@link EmployeeServiceImpl}. */
class EmployeeServiceImplTest {

    private EmployeeRepository employeeRepository;
    private DepartmentRepository departmentRepository;
    private DesignationRepository designationRepository;
    private EmployeeEventRepository eventRepository;
    private TenantUserRepository tenantUserRepository;
    private PasswordHasher passwordHasher;
    private EmployeeServiceImpl service;

    private static final EmployeeActorContext CTX = new EmployeeActorContext(
            "tenant-1", "hr@example.com", "HR_ADMIN", "user-1", null,
            List.of("employees:read_salary"));

    @BeforeEach
    void setUp() {
        employeeRepository = mock(EmployeeRepository.class);
        departmentRepository = mock(DepartmentRepository.class);
        designationRepository = mock(DesignationRepository.class);
        eventRepository = mock(EmployeeEventRepository.class);
        tenantUserRepository = mock(TenantUserRepository.class);
        passwordHasher = mock(PasswordHasher.class);
        service = new EmployeeServiceImpl(employeeRepository, departmentRepository, designationRepository,
                eventRepository, null, tenantUserRepository, passwordHasher);
        when(passwordHasher.hash(any())).thenAnswer(invocation -> "bcrypt(" + invocation.getArgument(0) + ")");
        when(tenantUserRepository.findByTenantIdAndEmailAndDeletedAtIsNull(any(), any()))
                .thenReturn(Optional.empty());

        when(employeeRepository.save(any(Employee.class))).thenAnswer(invocation -> {
            Employee e = invocation.getArgument(0);
            if (e.getId() == null) {
                e.setId("emp-generated");
            }
            return e;
        });
        when(employeeRepository.findAllEmployeeCodesByTenantId(any())).thenReturn(List.of("EMP-0007"));
    }

    private static EmployeeCreateRequest createRequest(String email) {
        return new EmployeeCreateRequest(
                "Asha", "Rao", email, "9999999999", "1998-04-12", "FEMALE",
                "Addr", "Pune", "MH", "411001",
                "dept-1", "desig-1", null,
                "FULL_TIME", null, null, "2026-01-05",
                "Pune office", new BigDecimal("50000.00"), null,
                "Mom", "8888888888", "HDFC", "123456789012", "HDFC0001234",
                null, null, "ABCDE1234F", "123456789012", "1234567890", "PF123",
                Boolean.TRUE, Boolean.FALSE,
                Boolean.FALSE, null, null, null);
    }

    @Test
    void createEmployeeHappyPathUsesTenantFromActorContextOnly() {
        Department dept = new Department();
        dept.setId("dept-1");
        dept.setTenantId("tenant-1");
        dept.setName("Engineering");
        when(departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("dept-1"), eq("tenant-1")))
                .thenReturn(Optional.of(dept));
        when(designationRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("desig-1"), eq("tenant-1")))
                .thenReturn(Optional.empty());
        // Designation lookup for the event/DTO: no designation row -> null title is fine,
        // but the reference guard above rejects unknown designations, so stub it present.
        com.workzenhr.modules.employees.domain.Designation desig = new com.workzenhr.modules.employees.domain.Designation();
        desig.setId("desig-1");
        desig.setTenantId("tenant-1");
        desig.setTitle("SDE");
        when(designationRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("desig-1"), eq("tenant-1")))
                .thenReturn(Optional.of(desig));
        when(departmentRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(any()))
                .thenReturn(List.of(dept));
        when(designationRepository.findByTenantIdAndDeletedAtIsNullOrderByTitleAsc(any()))
                .thenReturn(List.of(desig));

        EmployeeDTO dto = service.createEmployee(CTX, createRequest("Asha@Example.COM"));

        ArgumentCaptor<Employee> captor = ArgumentCaptor.forClass(Employee.class);
        verify(employeeRepository).save(captor.capture());
        Employee saved = captor.getValue();
        assertEquals("tenant-1", saved.getTenantId(), "tenant must come from actor context, never the DTO");
        assertEquals("EMP-0008", saved.getEmployeeCode());
        assertEquals("asha@example.com", saved.getEmail());
        assertEquals("ACTIVE", saved.getEmploymentStatus());
        assertEquals("9012", saved.getBankAccountLast4());
        assertEquals("234F", saved.getPanLast4());

        assertEquals("tenant-1", saved.getTenantId());
        assertEquals("EMP-0008", dto.employeeCode());
        assertEquals("Asha Rao", dto.name());
        assertEquals("Engineering", dto.departmentName());
        assertEquals("SDE", dto.designationTitle());
        assertEquals(new BigDecimal("50000.00"), dto.salaryMonthly(), "salary visible with read_salary permission");
        assertEquals(Boolean.FALSE, dto.hasLogin());

        ArgumentCaptor<EmployeeEvent> eventCaptor = ArgumentCaptor.forClass(EmployeeEvent.class);
        verify(eventRepository).save(eventCaptor.capture());
        assertEquals("HIRED", eventCaptor.getValue().getType());
        assertEquals("tenant-1", eventCaptor.getValue().getTenantId());
    }

    @Test
    void createEmployeeRejectsDuplicateEmailPerTenant() {
        when(employeeRepository.existsByTenantIdAndEmailIgnoreCaseAndDeletedAtIsNull(eq("tenant-1"), eq("dup@example.com")))
                .thenReturn(true);

        assertThrows(BusinessException.class,
                () -> service.createEmployee(CTX, createRequest("dup@example.com")));
        verify(employeeRepository, never()).save(any(Employee.class));
    }

    @Test
    void createEmployeeRejectsUnknownDepartmentReference() {
        when(departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("dept-1"), eq("tenant-1")))
                .thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createEmployee(CTX, createRequest("new@example.com")));
        assertTrue(ex.getMessage().contains("Department not found."));
        verify(employeeRepository, never()).save(any(Employee.class));
    }

    @Test
    void createEmployeeRequiresSalaryPermissionToSetSalary() {
        EmployeeActorContext noSalary = new EmployeeActorContext(
                "tenant-1", "hr@example.com", "HR_ADMIN", "user-1", null, List.of());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createEmployee(noSalary, createRequest("x@example.com")));
        assertTrue(ex.getMessage().contains("salary"));
        verify(employeeRepository, never()).save(any(Employee.class));
    }

    @Test
    void createEmployeeProbationMonthsForcesProbationStatus() {
        EmployeeCreateRequest request = new EmployeeCreateRequest(
                "Asha", "Rao", "p@example.com", null, null, null,
                null, null, null, null,
                null, null, null,
                "FULL_TIME", "ACTIVE", 6, "2026-01-05",
                null, null, null,
                null, null, null, null, null,
                null, null, null, null, null, null,
                null, null,
                Boolean.FALSE, null, null, null);

        EmployeeDTO dto = service.createEmployee(CTX, request);
        assertEquals("PROBATION", dto.employmentStatus());
    }

    @Test
    void getEmployeeDetailOtherTenantOrMissingThrows() {
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("emp-404"), eq("tenant-1")))
                .thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getEmployeeDetail(CTX, "emp-404"));
        assertEquals("Employee not found.", ex.getMessage());
    }

    @Test
    void getEmployeeDetailMasksSalaryWithoutPermissionAndFiltersSalaryEvents() {
        Employee employee = new Employee();
        employee.setId("emp-1");
        employee.setTenantId("tenant-1");
        employee.setEmployeeCode("EMP-0001");
        employee.setFirstName("Asha");
        employee.setLastName("Rao");
        employee.setEmail("asha@example.com");
        employee.setSalaryMonthly(new BigDecimal("50000.00"));
        employee.setJoiningDate("2026-01-05");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(employee));

        EmployeeEvent salaryEvent = new EmployeeEvent();
        salaryEvent.setId("ev-1");
        salaryEvent.setTenantId("tenant-1");
        salaryEvent.setEmployeeId("emp-1");
        salaryEvent.setType("SALARY_REVISION");
        salaryEvent.setDetail("amounts");
        EmployeeEvent hiredEvent = new EmployeeEvent();
        hiredEvent.setId("ev-2");
        hiredEvent.setTenantId("tenant-1");
        hiredEvent.setEmployeeId("emp-1");
        hiredEvent.setType("HIRED");
        hiredEvent.setDetail("joined");
        when(eventRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(eq("tenant-1"), eq("emp-1")))
                .thenReturn(List.of(salaryEvent, hiredEvent));

        EmployeeActorContext noSalary = new EmployeeActorContext(
                "tenant-1", "hr@example.com", "HR_ADMIN", "user-1", null, List.of());
        EmployeeDetailResponse detail = service.getEmployeeDetail(noSalary, "emp-1");

        assertNull(detail.employee().salaryMonthly());
        assertEquals(1, detail.events().size());
        assertEquals("HIRED", detail.events().get(0).type());
        assertTrue(detail.salaryStructures().isEmpty());
        assertTrue(detail.documents().isEmpty());
        assertTrue(detail.balances().isEmpty());
    }

    @Test
    void patchEmployeeDuplicateEmailRejected() {
        Employee employee = new Employee();
        employee.setId("emp-1");
        employee.setTenantId("tenant-1");
        employee.setFirstName("Asha");
        employee.setLastName("Rao");
        employee.setEmail("asha@example.com");
        employee.setJoiningDate("2026-01-05");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(employee));
        when(employeeRepository.existsByTenantIdAndEmailIgnoreCaseAndIdNotAndDeletedAtIsNull(
                eq("tenant-1"), eq("taken@example.com"), eq("emp-1"))).thenReturn(true);

        EmployeePatchRequest patch = new EmployeePatchRequest(
                null, null, "taken@example.com", null, null, null,
                null, null, null, null,
                null, null, null, null, null, null,
                null, null, null, null, null,
                null, null, null, null, null,
                null, null, null,
                null, null, null, null);

        assertThrows(BusinessException.class, () -> service.patchEmployee(CTX, "emp-1", patch));
    }

    private static EmployeeCreateRequest minimalCreateRequest(String email, String status) {
        return new EmployeeCreateRequest(
                "Asha", "Rao", email, null, null, null,
                null, null, null, null,
                null, null, null,
                "FULL_TIME", status, null, "2026-01-05",
                null, null, null,
                null, null, null, null, null,
                null, null, null, null, null, null,
                null, null,
                Boolean.FALSE, null, null, null);
    }

    private static EmployeeCreateRequest loginCreateRequest(String email, Boolean createLogin,
                                                            String password, String loginRole) {
        return new EmployeeCreateRequest(
                "Asha", "Rao", email, null, null, null,
                null, null, null, null,
                null, null, null,
                "FULL_TIME", null, null, "2026-01-05",
                null, null, null,
                null, null, null, null, null,
                null, null, null, null, null, null,
                null, null,
                createLogin, password, loginRole, null);
    }

    @Test
    void createLoginWithoutPasswordIsRejected() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createEmployee(CTX, loginCreateRequest("login@example.com", Boolean.TRUE, null, "EMPLOYEE")));
        assertTrue(ex.getMessage().contains("password"));
        verify(employeeRepository, never()).save(any(Employee.class));
        verify(tenantUserRepository, never()).save(any(TenantUser.class));
    }

    @Test
    void createLoginRejectsPasswordNotMeetingStrengthRules() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createEmployee(CTX, loginCreateRequest("login@example.com", Boolean.TRUE, "abc", "EMPLOYEE")));
        assertTrue(ex.getMessage().contains("8 characters"));
        verify(employeeRepository, never()).save(any(Employee.class));
        verify(tenantUserRepository, never()).save(any(TenantUser.class));
    }

    @Test
    void createLoginRejectsDuplicateLoginForTenant() {
        TenantUser existing = new TenantUser();
        existing.setId("tu-existing");
        existing.setTenantId("tenant-1");
        existing.setEmail("login@example.com");
        when(tenantUserRepository.findByTenantIdAndEmailAndDeletedAtIsNull(eq("tenant-1"), eq("login@example.com")))
                .thenReturn(Optional.of(existing));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createEmployee(CTX, loginCreateRequest("Login@Example.com", Boolean.TRUE, "Secret123", "EMPLOYEE")));
        assertTrue(ex.getMessage().contains("already exists"));
        verify(employeeRepository, never()).save(any(Employee.class));
        verify(tenantUserRepository, never()).save(any(TenantUser.class));
    }

    @Test
    void createLoginCreatesTenantUserLinkedToEmployeeWithHashedPassword() {
        EmployeeDTO dto = service.createEmployee(CTX,
                loginCreateRequest("login@example.com", Boolean.TRUE, "Secret123", "HR_MANAGER"));

        ArgumentCaptor<TenantUser> captor = ArgumentCaptor.forClass(TenantUser.class);
        verify(tenantUserRepository).save(captor.capture());
        TenantUser user = captor.getValue();
        assertEquals("tenant-1", user.getTenantId());
        assertEquals("login@example.com", user.getEmail());
        assertEquals("emp-generated", user.getEmployeeId(), "login must link to the new employee id");
        assertEquals("HR_MANAGER", user.getRole());
        assertEquals("ACTIVE", user.getStatus());
        assertEquals(Boolean.FALSE, user.getMustChangePassword());
        assertEquals(Boolean.TRUE, user.getEmailVerified());
        assertEquals("bcrypt(Secret123)", user.getPasswordHash());
        assertEquals(Boolean.TRUE, dto.hasLogin());
    }

    @Test
    void createLoginDefaultsRoleToEmployee() {
        service.createEmployee(CTX,
                loginCreateRequest("login@example.com", Boolean.TRUE, "Secret123", null));

        ArgumentCaptor<TenantUser> captor = ArgumentCaptor.forClass(TenantUser.class);
        verify(tenantUserRepository).save(captor.capture());
        assertEquals("EMPLOYEE", captor.getValue().getRole());
    }

    @Test
    void createLoginRejectsInvalidRole() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createEmployee(CTX,
                        loginCreateRequest("login@example.com", Boolean.TRUE, "Secret123", "SUPER_ADMIN")));
        assertTrue(ex.getMessage().contains("Invalid login role"));
        verify(tenantUserRepository, never()).save(any(TenantUser.class));
    }

    @Test
    void createLoginRejectsRoleAtOrAboveActorRank() {
        EmployeeActorContext hrManager = new EmployeeActorContext(
                "tenant-1", "hm@example.com", "HR_MANAGER", "user-2", null, List.of("employees:read_salary"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createEmployee(hrManager,
                        loginCreateRequest("login@example.com", Boolean.TRUE, "Secret123", "HR_ADMIN")));
        assertTrue(ex.getMessage().contains("equal to or above"));
        verify(tenantUserRepository, never()).save(any(TenantUser.class));
    }

    @Test
    void createLoginFalseCreatesNoTenantUser() {
        EmployeeDTO dto = service.createEmployee(CTX,
                loginCreateRequest("login@example.com", Boolean.FALSE, null, null));

        verify(tenantUserRepository, never()).save(any(TenantUser.class));
        verify(passwordHasher, never()).hash(any());
        assertEquals(Boolean.FALSE, dto.hasLogin());
    }

    @Test
    void createEmployeeBlockedWhenSeatPortRejects() {
        TenantSeatUsagePort seatPort = mock(TenantSeatUsagePort.class);
        doThrow(new BusinessException("SEAT_LIMIT", 403, "Seat limit reached."))
                .when(seatPort).assertSeatAvailableInTx(eq("tenant-1"), eq(1));
        EmployeeServiceImpl seatService = new EmployeeServiceImpl(
                employeeRepository, departmentRepository, designationRepository, eventRepository, seatPort);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> seatService.createEmployee(CTX, minimalCreateRequest("blocked@example.com", "ACTIVE")));
        assertEquals("SEAT_LIMIT", ex.errorCode());
        verify(employeeRepository, never()).save(any(Employee.class));
    }

    @Test
    void exitedCreateSkipsSeatPort() {
        TenantSeatUsagePort seatPort = mock(TenantSeatUsagePort.class);
        EmployeeServiceImpl seatService = new EmployeeServiceImpl(
                employeeRepository, departmentRepository, designationRepository, eventRepository, seatPort);

        EmployeeDTO dto = seatService.createEmployee(CTX, minimalCreateRequest("exited@example.com", "EXITED"));
        assertEquals("EXITED", dto.employmentStatus());
        verify(seatPort, never()).assertSeatAvailableInTx(any(), org.mockito.ArgumentMatchers.anyInt());
    }

    // ---------------------------------------------------------------- patch status guards

    private Employee existing(String status) {
        Employee e = new Employee();
        e.setId("emp-1");
        e.setTenantId("tenant-1");
        e.setFirstName("Asha");
        e.setLastName("Rao");
        e.setEmployeeCode("EMP-0001");
        e.setEmploymentStatus(status);
        e.setEmploymentType("FULL_TIME");
        e.setJoiningDate("2026-01-01");
        e.setCountry("IN");
        return e;
    }

    private static EmployeePatchRequest statusOnly(String status) {
        return new EmployeePatchRequest(null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, status, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null);
    }

    private TenantUser login(String role, String status) {
        TenantUser u = new TenantUser();
        u.setId("user-1");
        u.setTenantId("tenant-1");
        u.setEmployeeId("emp-1");
        u.setRole(role);
        u.setStatus(status);
        return u;
    }

    private void stubPatch(Employee employee, TenantUser user) {
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull("emp-1", "tenant-1"))
                .thenReturn(Optional.of(employee));
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1"))
                .thenReturn(Optional.of(user));
        when(employeeRepository.findAllEmployeeCodesByTenantId(any())).thenReturn(List.of());
    }

    @Test
    void patchToExitedDisablesLinkedLogin() {
        Employee e = existing("ACTIVE");
        TenantUser u = login("EMPLOYEE", "ACTIVE");
        stubPatch(e, u);

        service.patchEmployee(CTX, "emp-1", statusOnly("EXITED"));

        assertEquals("EXITED", e.getEmploymentStatus());
        assertEquals("DISABLED", u.getStatus());
        verify(tenantUserRepository).save(u);
    }

    @Test
    void patchFromExitedReenablesLogin() {
        Employee e = existing("EXITED");
        TenantUser u = login("EMPLOYEE", "DISABLED");
        stubPatch(e, u);

        service.patchEmployee(CTX, "emp-1", statusOnly("ACTIVE"));

        assertEquals("ACTIVE", e.getEmploymentStatus());
        assertEquals("ACTIVE", u.getStatus());
    }

    /** 12-arg @Autowired wiring with only the workflow producer present. */
    private EmployeeServiceImpl serviceWithWorkflow(WorkflowTriggerPort workflowPort) {
        @SuppressWarnings("unchecked")
        ObjectProvider<WorkflowTriggerPort> workflowProvider = mock(ObjectProvider.class);
        when(workflowProvider.getIfAvailable()).thenReturn(workflowPort);
        return new EmployeeServiceImpl(employeeRepository, departmentRepository, designationRepository,
                eventRepository, null, tenantUserRepository, passwordHasher, null, null, null, null,
                workflowProvider);
    }

    @Test
    void patchStatusChangeFiresEmployeeStatusChangedWorkflowEvent() {
        WorkflowTriggerPort workflowPort = mock(WorkflowTriggerPort.class);
        EmployeeServiceImpl wired = serviceWithWorkflow(workflowPort);
        Employee e = existing("ACTIVE");
        stubPatch(e, login("EMPLOYEE", "ACTIVE"));

        wired.patchEmployee(CTX, "emp-1", statusOnly("EXITED"));

        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(workflowPort).fire(eq("tenant-1"), eq("employee.statusChanged"), payload.capture());
        assertEquals(true, payload.getValue().contains("\"employeeId\":\"emp-1\""), payload.getValue());
        assertEquals(true, payload.getValue().contains("\"employeeCode\":\"EMP-0001\""), payload.getValue());
        assertEquals(true, payload.getValue().contains("\"oldStatus\":\"ACTIVE\""), payload.getValue());
        assertEquals(true, payload.getValue().contains("\"newStatus\":\"EXITED\""), payload.getValue());
    }

    @Test
    void patchWithUnchangedOrAbsentStatusDoesNotFireStatusChanged() {
        WorkflowTriggerPort workflowPort = mock(WorkflowTriggerPort.class);
        EmployeeServiceImpl wired = serviceWithWorkflow(workflowPort);
        Employee e = existing("ACTIVE");
        stubPatch(e, login("EMPLOYEE", "ACTIVE"));

        // Same status as current: not a change, no event.
        wired.patchEmployee(CTX, "emp-1", statusOnly("ACTIVE"));
        assertEquals("ACTIVE", e.getEmploymentStatus());
        // No status in the patch at all: also no event.
        wired.patchEmployee(CTX, "emp-1", statusOnly(null));

        verify(workflowPort, never()).fire(any(), any(), any());
    }

    @Test
    void patchTrackedChangeWithoutStatusChangeFiresEmployeeUpdated() {
        WorkflowTriggerPort workflowPort = mock(WorkflowTriggerPort.class);
        EmployeeServiceImpl wired = serviceWithWorkflow(workflowPort);
        Employee e = existing("ACTIVE");
        e.setDepartmentId("dept-1");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(e));
        Department dept2 = new Department();
        dept2.setId("dept-2");
        dept2.setTenantId("tenant-1");
        dept2.setName("Product");
        when(departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("dept-2"), eq("tenant-1")))
                .thenReturn(Optional.of(dept2));

        wired.patchEmployee(CTX, "emp-1", patchDeptAndStatus("dept-2", null));

        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(workflowPort).fire(eq("tenant-1"), eq("employee.updated"), payload.capture());
        assertEquals(true, payload.getValue().contains("\"employeeId\":\"emp-1\""), payload.getValue());
        assertEquals(true, payload.getValue().contains("\"employeeCode\":\"EMP-0001\""), payload.getValue());
        assertEquals(true, payload.getValue().contains("\"changedFields\":[\"departmentId\"]"), payload.getValue());
        verify(workflowPort, never()).fire(any(), eq("employee.statusChanged"), any());
    }

    @Test
    void patchStatusAndDepartmentChangeFiresOnlyStatusChangedNotUpdated() {
        WorkflowTriggerPort workflowPort = mock(WorkflowTriggerPort.class);
        EmployeeServiceImpl wired = serviceWithWorkflow(workflowPort);
        Employee e = existing("ACTIVE");
        e.setDepartmentId("dept-1");
        stubPatch(e, login("EMPLOYEE", "ACTIVE"));
        Department dept2 = new Department();
        dept2.setId("dept-2");
        dept2.setTenantId("tenant-1");
        dept2.setName("Product");
        when(departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("dept-2"), eq("tenant-1")))
                .thenReturn(Optional.of(dept2));

        wired.patchEmployee(CTX, "emp-1", patchDeptAndStatus("dept-2", "EXITED"));

        verify(workflowPort).fire(eq("tenant-1"), eq("employee.statusChanged"), any());
        verify(workflowPort, never()).fire(any(), eq("employee.updated"), any());
    }

    @Test
    void patchWithNoTrackedChangeDoesNotFireEmployeeUpdated() {
        WorkflowTriggerPort workflowPort = mock(WorkflowTriggerPort.class);
        EmployeeServiceImpl wired = serviceWithWorkflow(workflowPort);
        Employee e = existing("ACTIVE");
        stubPatch(e, login("EMPLOYEE", "ACTIVE"));
        EmployeePatchRequest patch = new EmployeePatchRequest("NewName",
                null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null,
                null, null);

        wired.patchEmployee(CTX, "emp-1", patch);

        verify(workflowPort, never()).fire(any(), any(), any());
    }

    @Test
    void nonOwnerCannotExitAnOwnerViaPatch() {
        Employee e = existing("ACTIVE");
        TenantUser u = login("OWNER", "ACTIVE");
        stubPatch(e, u);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.patchEmployee(CTX, "emp-1", statusOnly("EXITED")));

        assertEquals(403, ex.status());
        assertEquals("ACTIVE", e.getEmploymentStatus());
        verify(tenantUserRepository, never()).save(any(TenantUser.class));
    }

    @Test
    void patchRejectsWhenTargetLoginEqualsActorRank() {
        Employee e = existing("ACTIVE");
        TenantUser u = login("HR_ADMIN", "ACTIVE"); // CTX actor is HR_ADMIN
        stubPatch(e, u);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.patchEmployee(CTX, "emp-1", statusOnly("EXITED")));

        assertEquals(403, ex.status());
        assertEquals("ACTIVE", e.getEmploymentStatus());
    }

    // ---------------------------------------------------------------- detail leave balances

    private Employee detailledEmployee() {
        Employee employee = new Employee();
        employee.setId("emp-1");
        employee.setTenantId("tenant-1");
        employee.setEmployeeCode("EMP-0001");
        employee.setFirstName("Asha");
        employee.setLastName("Rao");
        employee.setEmail("asha@example.com");
        employee.setJoiningDate("2026-01-05");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(employee));
        when(eventRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(eq("tenant-1"), eq("emp-1")))
                .thenReturn(List.of());
        return employee;
    }

    private static ObjectProvider<EssLeavePort> leaveProvider(EssLeavePort port) {
        org.springframework.beans.factory.support.StaticListableBeanFactory beans =
                new org.springframework.beans.factory.support.StaticListableBeanFactory();
        beans.addBean("essLeave", port);
        return beans.getBeanProvider(EssLeavePort.class);
    }

    @Test
    void detailPopulatesLeaveBalancesThroughPort() {
        detailledEmployee();
        EssLeavePort port = mock(EssLeavePort.class);
        when(port.getLeaveBalances("tenant-1", "emp-1", null)).thenReturn(List.of(
                new EssLeaveBalanceData("lt-1", "Casual", "emerald", 2026,
                        new BigDecimal("12"), new BigDecimal("3"), new BigDecimal("1"),
                        new BigDecimal("2"), new BigDecimal("8"))));
        EmployeeServiceImpl withLeave = new EmployeeServiceImpl(
                employeeRepository, departmentRepository, designationRepository, eventRepository,
                null, tenantUserRepository, passwordHasher, leaveProvider(port));

        EmployeeDetailResponse detail = withLeave.getEmployeeDetail(CTX, "emp-1");

        assertEquals(1, detail.balances().size());
        assertEquals("Casual", detail.balances().get(0).leaveTypeName());
        assertEquals(new BigDecimal("8"), detail.balances().get(0).available());
    }

    @Test
    void detailStaysAvailableWhenLeavePortFails() {
        detailledEmployee();
        EssLeavePort port = mock(EssLeavePort.class);
        when(port.getLeaveBalances(eq("tenant-1"), eq("emp-1"), any()))
                .thenThrow(new IllegalStateException("leave down"));
        EmployeeServiceImpl withLeave = new EmployeeServiceImpl(
                employeeRepository, departmentRepository, designationRepository, eventRepository,
                null, tenantUserRepository, passwordHasher, leaveProvider(port));

        EmployeeDetailResponse detail = withLeave.getEmployeeDetail(CTX, "emp-1");

        assertTrue(detail.balances().isEmpty());
        assertEquals("Asha Rao", detail.employee().name());
    }

    // ---------------------------------------------------------------- V15 history / rehire / location

    private EmployeeServiceImpl serviceWithHistory(EmployeeHistoryRepository historyRepository,
                                                   OfficeLocationRepository locationRepository,
                                                   TenantSeatUsagePort seatPort) {
        return new EmployeeServiceImpl(employeeRepository, departmentRepository, designationRepository,
                eventRepository, seatPort, tenantUserRepository, passwordHasher, null,
                historyRepository, locationRepository, null, null);
    }

    private static EmployeePatchRequest patchDeptAndStatus(String departmentId, String status) {
        return new EmployeePatchRequest(
                null, null, null, null, null, null, null, null, null, null,
                departmentId, null, null, null, status,
                null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null);
    }

    @Test
    void patchWritesHistoryRowsForDepartmentAndStatusChanges() {
        Employee employee = existing("ACTIVE");
        employee.setDepartmentId("dept-1");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(employee));
        Department dept2 = new Department();
        dept2.setId("dept-2");
        dept2.setTenantId("tenant-1");
        dept2.setName("Product");
        when(departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("dept-2"), eq("tenant-1")))
                .thenReturn(Optional.of(dept2));
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull(eq("emp-1"))).thenReturn(Optional.empty());
        EmployeeHistoryRepository historyRepository = mock(EmployeeHistoryRepository.class);
        EmployeeServiceImpl v15 = serviceWithHistory(historyRepository, mock(OfficeLocationRepository.class), null);

        v15.patchEmployee(CTX, "emp-1", patchDeptAndStatus("dept-2", "EXITED"));

        ArgumentCaptor<EmployeeHistory> captor = ArgumentCaptor.forClass(EmployeeHistory.class);
        verify(historyRepository, times(2)).save(captor.capture());
        List<EmployeeHistory> rows = captor.getAllValues();
        assertEquals("departmentId", rows.get(0).getFieldName());
        assertEquals("dept-1", rows.get(0).getOldValue());
        assertEquals("dept-2", rows.get(0).getNewValue());
        assertEquals("employmentStatus", rows.get(1).getFieldName());
        assertEquals("ACTIVE", rows.get(1).getOldValue());
        assertEquals("EXITED", rows.get(1).getNewValue());
        for (EmployeeHistory row : rows) {
            assertEquals("tenant-1", row.getTenantId());
            assertEquals("emp-1", row.getEmployeeId());
            assertEquals("hr@example.com", row.getChangedBy());
            assertTrue(row.getEffectiveFrom() != null);
        }
    }

    @Test
    void patchWithNoTrackedChangeWritesNoHistory() {
        Employee employee = existing("ACTIVE");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(employee));
        EmployeeHistoryRepository historyRepository = mock(EmployeeHistoryRepository.class);
        EmployeeServiceImpl v15 = serviceWithHistory(historyRepository, mock(OfficeLocationRepository.class), null);
        EmployeePatchRequest patch = new EmployeePatchRequest("NewName",
                null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null,
                null, null, null);

        v15.patchEmployee(CTX, "emp-1", patch);

        verify(historyRepository, never()).save(any(EmployeeHistory.class));
    }

    @Test
    void listHistoryReturnsCapturedRowsNewestFirst() {
        Employee employee = existing("ACTIVE");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(employee));
        EmployeeHistory row = new EmployeeHistory();
        row.setId("h-1");
        row.setTenantId("tenant-1");
        row.setEmployeeId("emp-1");
        row.setFieldName("managerId");
        row.setOldValue("mgr-old");
        row.setNewValue("mgr-new");
        row.setEffectiveFrom(java.time.LocalDate.of(2026, 12, 1));
        row.setChangedBy("hr@example.com");
        EmployeeHistoryRepository historyRepository = mock(EmployeeHistoryRepository.class);
        when(historyRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(eq("tenant-1"), eq("emp-1")))
                .thenReturn(List.of(row));
        EmployeeServiceImpl v15 = serviceWithHistory(historyRepository, mock(OfficeLocationRepository.class), null);

        List<EmployeeHistoryDTO> history = v15.listEmployeeHistory(CTX, "emp-1");

        assertEquals(1, history.size());
        assertEquals("managerId", history.get(0).fieldName());
        assertEquals("mgr-old", history.get(0).oldValue());
        assertEquals("mgr-new", history.get(0).newValue());
        assertEquals("2026-12-01", history.get(0).effectiveFrom());
    }

    private Employee exitedSource() {
        Employee source = existing("EXITED");
        source.setId("emp-old");
        source.setEmployeeCode("EMP-0001");
        source.setEmail("asha@example.com");
        source.setDepartmentId("dept-1");
        source.setSalaryMonthly(new BigDecimal("40000.00"));
        return source;
    }

    private static RehireRequest rehireRequest(String joiningDate) {
        return new RehireRequest(joiningDate, null, null, null, null, null, null, null, null, null, null);
    }

    @Test
    void rehireCreatesLinkedRecordAndLeavesSourceExited() {
        Employee source = exitedSource();
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("emp-old"), eq("tenant-1")))
                .thenReturn(Optional.of(source));
        Department dept = new Department();
        dept.setId("dept-1");
        dept.setTenantId("tenant-1");
        dept.setName("Engineering");
        when(departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("dept-1"), eq("tenant-1")))
                .thenReturn(Optional.of(dept));
        when(employeeRepository.findAllEmployeeCodesByTenantId(any())).thenReturn(List.of("EMP-0001"));

        EmployeeDTO dto = service.rehireEmployee(CTX, "emp-old", rehireRequest("2026-02-01"));

        ArgumentCaptor<Employee> captor = ArgumentCaptor.forClass(Employee.class);
        verify(employeeRepository).save(captor.capture());
        Employee created = captor.getValue();
        assertEquals("emp-old", created.getPreviousEmploymentId());
        assertEquals("EMP-0002", created.getEmployeeCode());
        assertEquals("asha@example.com", created.getEmail(), "source email is reused for the rehire episode");
        assertEquals("ACTIVE", created.getEmploymentStatus());
        assertEquals("EXITED", source.getEmploymentStatus(), "source record stays EXITED (no restore)");
        assertEquals("emp-old", dto.previousEmploymentId());
        assertEquals("EMP-0002", dto.employeeCode());
    }

    @Test
    void rehireRejectsNonExitedSource() {
        Employee source = exitedSource();
        source.setEmploymentStatus("ACTIVE");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("emp-old"), eq("tenant-1")))
                .thenReturn(Optional.of(source));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.rehireEmployee(CTX, "emp-old", rehireRequest("2026-02-01")));
        assertTrue(ex.getMessage().contains("exited"));
        verify(employeeRepository, never()).save(any(Employee.class));
    }

    @Test
    void rehireBlockedWhenSeatPortRejects() {
        Employee source = exitedSource();
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("emp-old"), eq("tenant-1")))
                .thenReturn(Optional.of(source));
        Department dept = new Department();
        dept.setId("dept-1");
        dept.setTenantId("tenant-1");
        dept.setName("Engineering");
        when(departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("dept-1"), eq("tenant-1")))
                .thenReturn(Optional.of(dept));
        when(employeeRepository.findAllEmployeeCodesByTenantId(any())).thenReturn(List.of("EMP-0001"));
        TenantSeatUsagePort seatPort = mock(TenantSeatUsagePort.class);
        doThrow(new BusinessException("SEAT_LIMIT", 403, "Seat limit reached."))
                .when(seatPort).assertSeatAvailableInTx(eq("tenant-1"), eq(1));
        EmployeeServiceImpl v15 = serviceWithHistory(mock(EmployeeHistoryRepository.class),
                mock(OfficeLocationRepository.class), seatPort);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> v15.rehireEmployee(CTX, "emp-old", rehireRequest("2026-02-01")));
        assertEquals("SEAT_LIMIT", ex.errorCode());
        verify(employeeRepository, never()).save(any(Employee.class));
    }

    private static EmployeePatchRequest patchLocationOnly(String locationId) {
        return new EmployeePatchRequest(
                null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null,
                null, null, locationId);
    }

    @Test
    void patchLocationAppliesAndWritesHistory() {
        Employee employee = existing("ACTIVE");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(employee));
        OfficeLocation location = new OfficeLocation();
        location.setId("loc-1");
        location.setTenantId("tenant-1");
        location.setName("Pune HQ");
        OfficeLocationRepository locationRepository = mock(OfficeLocationRepository.class);
        when(locationRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("loc-1"), eq("tenant-1")))
                .thenReturn(Optional.of(location));
        EmployeeHistoryRepository historyRepository = mock(EmployeeHistoryRepository.class);
        EmployeeServiceImpl v15 = serviceWithHistory(historyRepository, locationRepository, null);

        EmployeeDTO dto = v15.patchEmployee(CTX, "emp-1", patchLocationOnly("loc-1"));

        assertEquals("loc-1", employee.getLocationId());
        assertEquals("loc-1", dto.locationId());
        ArgumentCaptor<EmployeeHistory> captor = ArgumentCaptor.forClass(EmployeeHistory.class);
        verify(historyRepository).save(captor.capture());
        assertEquals("locationId", captor.getValue().getFieldName());
        assertNull(captor.getValue().getOldValue());
        assertEquals("loc-1", captor.getValue().getNewValue());
    }

    @Test
    void patchUnknownLocationRejected() {
        Employee employee = existing("ACTIVE");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(employee));
        OfficeLocationRepository locationRepository = mock(OfficeLocationRepository.class);
        when(locationRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("loc-ghost"), eq("tenant-1")))
                .thenReturn(Optional.empty());
        EmployeeServiceImpl v15 = serviceWithHistory(mock(EmployeeHistoryRepository.class), locationRepository, null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> v15.patchEmployee(CTX, "emp-1", patchLocationOnly("loc-ghost")));
        assertEquals("Location not found.", ex.getMessage());
        verify(employeeRepository, never()).save(any(Employee.class));
    }

    // ---------------------------------------------------------------- custom fields on detail (round 2)

    private EmployeeServiceImpl serviceWithCustomFields(CustomFieldService customFieldService) {
        return new EmployeeServiceImpl(employeeRepository, departmentRepository, designationRepository,
                eventRepository, null, tenantUserRepository, passwordHasher, null,
                null, null, null, null, customFieldService);
    }

    private static CustomFieldDef cfDef(String id, String key, boolean sensitive) {
        CustomFieldDef d = new CustomFieldDef();
        d.setId(id);
        d.setTenantId("tenant-1");
        d.setEntityType("EMPLOYEE");
        d.setFieldKey(key);
        d.setLabel(key);
        d.setFieldType("TEXT");
        d.setRequired(Boolean.FALSE);
        d.setSensitive(sensitive);
        d.setSortOrder(0);
        d.setActive(Boolean.TRUE);
        return d;
    }

    private static CustomFieldValue cfValue(String id, String defId, String text) {
        CustomFieldValue v = new CustomFieldValue();
        v.setId(id);
        v.setTenantId("tenant-1");
        v.setEntityType("EMPLOYEE");
        v.setEntityId("emp-1");
        v.setFieldDefId(defId);
        v.setValueText(text);
        return v;
    }

    private static CustomFieldValueDTO cfByKey(List<CustomFieldValueDTO> list, String key) {
        return list.stream().filter(d -> d.fieldKey().equals(key)).findFirst().orElseThrow();
    }

    @Test
    void detailIncludesCustomFieldsSensitiveMaskedWithoutSalaryPermission() {
        detailledEmployee();
        CustomFieldDefRepository defRepository = mock(CustomFieldDefRepository.class);
        CustomFieldValueRepository valueRepository = mock(CustomFieldValueRepository.class);
        when(defRepository.findByTenantIdAndEntityTypeAndDeletedAtIsNullAndActiveTrueOrderBySortOrderAscFieldKeyAsc(
                eq("tenant-1"), eq("EMPLOYEE"))).thenReturn(List.of(
                cfDef("def-sec", "pan_card", true),
                cfDef("def-plain", "nickname", false)));
        when(valueRepository.findByTenantIdAndEntityTypeAndEntityId(
                eq("tenant-1"), eq("EMPLOYEE"), eq("emp-1"))).thenReturn(List.of(
                cfValue("val-sec", "def-sec", "ABCDE1234F"),
                cfValue("val-plain", "def-plain", "hi")));
        CustomFieldService realCustomFields = new CustomFieldServiceImpl(
                employeeRepository, defRepository, valueRepository);
        EmployeeServiceImpl facade = serviceWithCustomFields(realCustomFields);

        EmployeeActorContext noSalary = new EmployeeActorContext(
                "tenant-1", "hr@example.com", "HR_ADMIN", "user-1", null, List.of());
        EmployeeDetailResponse maskedDetail = facade.getEmployeeDetail(noSalary, "emp-1");

        assertNotNull(maskedDetail.customFields());
        assertEquals(2, maskedDetail.customFields().size());
        CustomFieldValueDTO masked = cfByKey(maskedDetail.customFields(), "pan_card");
        assertTrue(masked.sensitive());
        assertTrue(masked.masked());
        assertTrue(masked.hasValue());
        assertNull(masked.value());
        assertEquals("hi", cfByKey(maskedDetail.customFields(), "nickname").value());

        EmployeeDetailResponse visibleDetail = facade.getEmployeeDetail(CTX, "emp-1");
        CustomFieldValueDTO visible = cfByKey(visibleDetail.customFields(), "pan_card");
        assertFalse(visible.masked());
        assertEquals("ABCDE1234F", visible.value());
    }

    @Test
    void detailPassesDetailSalaryGateToCustomFieldService() {
        detailledEmployee();
        CustomFieldService customFieldService = mock(CustomFieldService.class);
        when(customFieldService.valuesForDetail(any(), any(), org.mockito.ArgumentMatchers.anyBoolean()))
                .thenReturn(List.of());
        EmployeeServiceImpl facade = serviceWithCustomFields(customFieldService);

        EmployeeActorContext noSalary = new EmployeeActorContext(
                "tenant-1", "hr@example.com", "HR_ADMIN", "user-1", null, List.of());
        EmployeeDetailResponse detail = facade.getEmployeeDetail(noSalary, "emp-1");

        // Wired but empty: empty list, distinguishable from legacy null.
        assertNotNull(detail.customFields());
        assertTrue(detail.customFields().isEmpty());
        verify(customFieldService).valuesForDetail(eq("tenant-1"), eq("emp-1"), eq(false));

        facade.getEmployeeDetail(CTX, "emp-1");
        verify(customFieldService).valuesForDetail(eq("tenant-1"), eq("emp-1"), eq(true));
    }

    @Test
    void legacyDetailConstructionLeavesCustomFieldsNull() {
        detailledEmployee();

        // `service` is the legacy 7-arg construction (no custom-field service).
        EmployeeDetailResponse detail = service.getEmployeeDetail(CTX, "emp-1");
        assertNull(detail.customFields(), "unwired detail assembly must keep customFields null");

        // Compat 8-arg DTO constructor defaults customFields to null; the
        // canonical constructor preserves a supplied list.
        EmployeeDetailResponse compat = new EmployeeDetailResponse(
                detail.employee(), null, null, null, List.of(), List.of(), List.of(), List.of());
        assertNull(compat.customFields());
        CustomFieldValueDTO entry = new CustomFieldValueDTO(
                "def-1", "nickname", "nickname", "TEXT", null, false, false, "hi", false, true);
        EmployeeDetailResponse canonical = new EmployeeDetailResponse(
                detail.employee(), null, null, null, List.of(), List.of(), List.of(), List.of(),
                List.of(entry));
        assertEquals(1, canonical.customFields().size());
        assertEquals("hi", canonical.customFields().get(0).value());
    }

    @Test
    void getEmployeeDetailWiresSalaryAndDocumentHistoryPorts() {
        Employee employee = new Employee();
        employee.setId("emp-1");
        employee.setTenantId("tenant-1");
        employee.setEmployeeCode("EMP-0001");
        employee.setFirstName("Asha");
        employee.setLastName("Rao");
        employee.setEmail("asha@example.com");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(employee));
        when(eventRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(eq("tenant-1"), eq("emp-1")))
                .thenReturn(List.of());

        EmployeeSalaryHistoryPort salaryPort = mock(EmployeeSalaryHistoryPort.class);
        when(salaryPort.salaryStructures("tenant-1", "emp-1")).thenReturn(List.of(
                new EmployeeSalaryHistoryPort.SalaryStructureFact("ss-1", "emp-1",
                        new BigDecimal("40000.00"), new BigDecimal("16000.00"), new BigDecimal("4000.00"),
                        new BigDecimal("2000.00"), "2026-04-01", "revision", "2026-03-25T10:15")));
        EmployeeDocumentHistoryPort documentPort = mock(EmployeeDocumentHistoryPort.class);
        when(documentPort.documentsForEmployee(eq("tenant-1"), eq("emp-1"), any(), any()))
                .thenReturn(List.of(new EmployeeDocumentHistoryPort.DocumentFact("d-1", "Offer letter",
                        "LETTER", "emp-1", "Asha Rao", 2048L, "application/pdf", "HR", null,
                        "hr@acme.test", "2026-05-01T09:00:00Z")));
        service.setSalaryHistoryPort(salaryPort);
        service.setDocumentHistoryPort(documentPort);

        EmployeeActorContext noSalary = new EmployeeActorContext(
                "tenant-1", "hr@example.com", "HR_ADMIN", "user-1", null, List.of());
        EmployeeDetailResponse masked = service.getEmployeeDetail(noSalary, "emp-1");
        assertTrue(masked.salaryStructures().isEmpty(), "salary history stays gated by salary permission");
        assertEquals(1, masked.documents().size());
        assertEquals("Offer letter", masked.documents().get(0).name());

        EmployeeDetailResponse withSalary = service.getEmployeeDetail(CTX, "emp-1");
        assertEquals(1, withSalary.salaryStructures().size());
        assertEquals("Asha Rao", withSalary.salaryStructures().get(0).employeeName());
        assertEquals("2026-04-01", withSalary.salaryStructures().get(0).effectiveFrom());
    }
}
