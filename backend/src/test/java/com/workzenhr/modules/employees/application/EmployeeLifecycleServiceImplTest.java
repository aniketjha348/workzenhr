package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.application.PasswordHasher;
import com.workzenhr.modules.auth.domain.Session;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.SessionRepository;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.infrastructure.DepartmentRepository;
import com.workzenhr.modules.employees.infrastructure.DesignationRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeEventRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Unit tests (Mockito, no Spring/DB) for {@link EmployeeLifecycleServiceImpl}. */
class EmployeeLifecycleServiceImplTest {

    private EmployeeRepository employeeRepository;
    private EmployeeEventRepository eventRepository;
    private TenantUserRepository tenantUserRepository;
    private SessionRepository sessionRepository;
    private PasswordHasher passwordHasher;
    private EmployeeLifecycleServiceImpl service;

    private static final EmployeeActorContext CTX = new EmployeeActorContext(
            "tenant-1", "hr@example.com", "HR_ADMIN", "user-9", "emp-actor", List.of());

    @BeforeEach
    void setUp() {
        employeeRepository = mock(EmployeeRepository.class);
        eventRepository = mock(EmployeeEventRepository.class);
        tenantUserRepository = mock(TenantUserRepository.class);
        sessionRepository = mock(SessionRepository.class);
        passwordHasher = mock(PasswordHasher.class);
        when(passwordHasher.hash(any())).thenReturn("hashed-temp");
        service = new EmployeeLifecycleServiceImpl(employeeRepository, eventRepository,
                mock(DepartmentRepository.class), mock(DesignationRepository.class),
                tenantUserRepository, sessionRepository, passwordHasher);
        when(employeeRepository.save(any(Employee.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(tenantUserRepository.save(any(TenantUser.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private TenantUser login(String employeeId, String tenantId, String status) {
        TenantUser user = new TenantUser();
        user.setId("user-1");
        user.setTenantId(tenantId);
        user.setEmployeeId(employeeId);
        user.setEmail("asha@example.com");
        user.setRole("EMPLOYEE");
        user.setStatus(status);
        return user;
    }

    private Session session(String tenantId) {
        Session s = new Session();
        s.setId("sess-1");
        s.setUserType("TENANT");
        s.setUserId("user-1");
        s.setTenantId(tenantId);
        s.setExpiresAt(LocalDateTime.now().plusDays(1));
        return s;
    }

    private Employee employee(String id, String status) {
        Employee e = new Employee();
        e.setId(id);
        e.setTenantId("tenant-1");
        e.setEmployeeCode("EMP-0001");
        e.setFirstName("Asha");
        e.setLastName("Rao");
        e.setEmail("asha@example.com");
        e.setEmploymentStatus(status);
        e.setJoiningDate("2026-01-05");
        if ("EXITED".equals(status)) {
            e.setExitDate("2026-05-01");
        }
        return e;
    }

    private void stubFound(Employee e) {
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq(e.getId()), eq("tenant-1")))
                .thenReturn(Optional.of(e));
    }

    @Test
    void reinstateFromActiveIsInvalidTransition() {
        stubFound(employee("emp-1", "ACTIVE"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.updateEmployeeStatus(CTX, "emp-1", new EmployeeStatusActionRequest("reinstate", null)));
        assertTrue(ex.getMessage().contains("Only an exited employee"));
        verify(employeeRepository, never()).save(any(Employee.class));
    }

    @Test
    void exitFromExitedIsInvalidTransition() {
        stubFound(employee("emp-1", "EXITED"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.updateEmployeeStatus(CTX, "emp-1", new EmployeeStatusActionRequest("exit", "2026-06-01")));
        assertTrue(ex.getMessage().contains("already exited"));
        verify(employeeRepository, never()).save(any(Employee.class));
    }

    @Test
    void exitWithoutExitDateRejected() {
        stubFound(employee("emp-1", "ACTIVE"));

        assertThrows(BusinessException.class,
                () -> service.updateEmployeeStatus(CTX, "emp-1", new EmployeeStatusActionRequest("exit", null)));
        verify(employeeRepository, never()).save(any(Employee.class));
    }

    @Test
    void unknownActionRejected() {
        stubFound(employee("emp-1", "ACTIVE"));

        assertThrows(BusinessException.class,
                () -> service.updateEmployeeStatus(CTX, "emp-1", new EmployeeStatusActionRequest("suspend", null)));
    }

    @Test
    void exitHappyPathSetsStatusAndExitDate() {
        Employee e = employee("emp-1", "ACTIVE");
        stubFound(e);

        EmployeeDTO dto = service.updateEmployeeStatus(CTX, "emp-1",
                new EmployeeStatusActionRequest("exit", "2026-06-01"));

        assertEquals("EXITED", dto.employmentStatus());
        assertEquals("2026-06-01", dto.exitDate());
        assertEquals("EXITED", e.getEmploymentStatus());
    }

    @Test
    void reinstateFromExitedClearsExitDate() {
        Employee e = employee("emp-1", "EXITED");
        stubFound(e);

        EmployeeDTO dto = service.updateEmployeeStatus(CTX, "emp-1",
                new EmployeeStatusActionRequest("reinstate", null));

        assertEquals("ACTIVE", dto.employmentStatus());
        assertNull(dto.exitDate());
    }

    @Test
    void selfStatusChangeRejected() {
        Employee e = employee("emp-actor", "ACTIVE");
        stubFound(e);

        assertThrows(BusinessException.class,
                () -> service.updateEmployeeStatus(CTX, "emp-actor", new EmployeeStatusActionRequest("activate", null)));
    }

    @Test
    void statusActionOnMissingEmployeeOtherTenantThrows() {
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("emp-x"), eq("tenant-1")))
                .thenReturn(Optional.empty());

        assertThrows(BusinessException.class,
                () -> service.updateEmployeeStatus(CTX, "emp-x", new EmployeeStatusActionRequest("activate", null)));
    }

    @Test
    void deleteThenRestoreHappyPath() {
        Employee e = employee("emp-1", "ACTIVE");
        stubFound(e);

        EmployeeDTO deleted = service.deleteEmployee(CTX, "emp-1");
        assertEquals("emp-1", deleted.id());
        assertTrue(e.getDeletedAt() != null);

        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNotNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(e));
        EmployeeDTO restored = service.restoreEmployee(CTX, "emp-1");
        assertEquals("emp-1", restored.id());
        assertNull(e.getDeletedAt());
    }

    @Test
    void restoreLiveRecordRejectedAsNotDeleted() {
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNotNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.empty());
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(employee("emp-1", "ACTIVE")));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.restoreEmployee(CTX, "emp-1"));
        assertTrue(ex.getMessage().contains("not deleted"));
    }

    @Test
    void resetPasswordForExitedEmployeeRejected() {
        stubFound(employee("emp-1", "EXITED"));

        assertThrows(BusinessException.class,
                () -> service.resetEmployeePassword(CTX, "emp-1"));
    }

    @Test
    void resetPasswordIssuesTempPasswordHashesItAndRevokesSessions() {
        stubFound(employee("emp-1", "ACTIVE"));
        TenantUser user = login("emp-1", "tenant-1", "ACTIVE");
        user.setFailedLoginCount(3);
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1")).thenReturn(Optional.of(user));
        Session live = session("tenant-1");
        when(sessionRepository.findByUserTypeAndUserIdAndRevokedAtIsNull("TENANT", "user-1"))
                .thenReturn(List.of(live));

        PasswordResetResponse response = service.resetEmployeePassword(CTX, "emp-1");

        assertNotNull(response.tempPassword());
        assertEquals(14, response.tempPassword().length());
        assertTrue(response.tempPassword().matches(".*[A-Za-z].*"), "temp password must contain a letter");
        assertTrue(response.tempPassword().matches(".*[0-9].*"), "temp password must contain a digit");
        assertEquals("hashed-temp", user.getPasswordHash());
        assertEquals(Boolean.TRUE, user.getMustChangePassword());
        assertEquals(0, user.getFailedLoginCount());
        assertNotNull(live.getRevokedAt());
        verify(passwordHasher).hash(response.tempPassword());
        verify(tenantUserRepository).save(user);
    }

    @Test
    void resetPasswordWithoutLinkedLoginRejected() {
        stubFound(employee("emp-1", "ACTIVE"));
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1")).thenReturn(Optional.empty());

        assertThrows(BusinessException.class, () -> service.resetEmployeePassword(CTX, "emp-1"));
        verify(tenantUserRepository, never()).save(any(TenantUser.class));
        verifyNoInteractions(passwordHasher);
    }

    @Test
    void resetPasswordNeverReEnablesADisabledLogin() {
        stubFound(employee("emp-1", "ACTIVE"));
        TenantUser user = login("emp-1", "tenant-1", "DISABLED");
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1")).thenReturn(Optional.of(user));

        service.resetEmployeePassword(CTX, "emp-1");

        assertEquals("DISABLED", user.getStatus());
        assertEquals("hashed-temp", user.getPasswordHash());
    }

    @Test
    void exitDisablesLinkedLoginAndRevokesSessions() {
        Employee e = employee("emp-1", "ACTIVE");
        stubFound(e);
        TenantUser user = login("emp-1", "tenant-1", "ACTIVE");
        Session live = session("tenant-1");
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1")).thenReturn(Optional.of(user));
        when(sessionRepository.findByUserTypeAndUserIdAndRevokedAtIsNull("TENANT", "user-1"))
                .thenReturn(List.of(live));

        service.updateEmployeeStatus(CTX, "emp-1", new EmployeeStatusActionRequest("exit", "2026-06-01"));

        assertEquals("DISABLED", user.getStatus());
        verify(tenantUserRepository).save(user);
        assertNotNull(live.getRevokedAt());
        verify(sessionRepository).saveAll(anyList());
    }

    @Test
    void exitWithNoLinkedLoginIsNoOpForAuth() {
        Employee e = employee("emp-1", "ACTIVE");
        stubFound(e);
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1")).thenReturn(Optional.empty());

        EmployeeDTO dto = service.updateEmployeeStatus(CTX, "emp-1",
                new EmployeeStatusActionRequest("exit", "2026-06-01"));

        assertEquals("EXITED", dto.employmentStatus());
        verify(tenantUserRepository, never()).save(any(TenantUser.class));
        verifyNoInteractions(sessionRepository);
    }

    @Test
    void exitIgnoresLoginFromAnotherTenant() {
        Employee e = employee("emp-1", "ACTIVE");
        stubFound(e);
        TenantUser foreign = login("emp-1", "tenant-2", "ACTIVE");
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1")).thenReturn(Optional.of(foreign));

        service.updateEmployeeStatus(CTX, "emp-1", new EmployeeStatusActionRequest("exit", "2026-06-01"));

        assertEquals("ACTIVE", foreign.getStatus());
        verify(tenantUserRepository, never()).save(any(TenantUser.class));
        verifyNoInteractions(sessionRepository);
    }

    @Test
    void reinstateRestoresLoginToActive() {
        Employee e = employee("emp-1", "EXITED");
        stubFound(e);
        TenantUser user = login("emp-1", "tenant-1", "DISABLED");
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1")).thenReturn(Optional.of(user));

        service.updateEmployeeStatus(CTX, "emp-1", new EmployeeStatusActionRequest("reinstate", null));

        assertEquals("ACTIVE", user.getStatus());
        verify(tenantUserRepository).save(user);
        verifyNoInteractions(sessionRepository);
    }

    @Test
    void deleteSnapshotsLoginStatusDisablesLoginAndRevokesSessions() {
        Employee e = employee("emp-1", "ACTIVE");
        stubFound(e);
        TenantUser user = login("emp-1", "tenant-1", "ACTIVE");
        Session live = session("tenant-1");
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1")).thenReturn(Optional.of(user));
        when(sessionRepository.findByUserTypeAndUserIdAndRevokedAtIsNull("TENANT", "user-1"))
                .thenReturn(List.of(live));

        service.deleteEmployee(CTX, "emp-1");

        assertEquals("ACTIVE", e.getLoginStatusBeforeDelete());
        assertEquals("DISABLED", user.getStatus());
        assertNotNull(live.getRevokedAt());
        verify(sessionRepository).saveAll(anyList());
    }

    @Test
    void restoreRestoresSnapshottedLoginStatus() {
        Employee e = employee("emp-1", "ACTIVE");
        e.setDeletedAt(java.time.Instant.now());
        e.setLoginStatusBeforeDelete("ACTIVE");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNotNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(e));
        TenantUser user = login("emp-1", "tenant-1", "DISABLED");
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1")).thenReturn(Optional.of(user));

        service.restoreEmployee(CTX, "emp-1");

        assertEquals("ACTIVE", user.getStatus());
        assertNull(e.getLoginStatusBeforeDelete());
        verify(tenantUserRepository).save(user);
    }

    @Test
    void restoreConsumesASeatForNonExitedEmployee() {
        Employee e = employee("emp-1", "ACTIVE");
        e.setDeletedAt(java.time.Instant.now());
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNotNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(e));
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1")).thenReturn(Optional.empty());
        com.workzenhr.platform.tenant.TenantSeatUsagePort seats =
                mock(com.workzenhr.platform.tenant.TenantSeatUsagePort.class);
        EmployeeLifecycleServiceImpl withSeats = new EmployeeLifecycleServiceImpl(
                employeeRepository, eventRepository, mock(DepartmentRepository.class),
                mock(DesignationRepository.class), tenantUserRepository, sessionRepository,
                passwordHasher, seats);

        withSeats.restoreEmployee(CTX, "emp-1");

        verify(seats).assertSeatAvailableInTx("tenant-1", 1);
    }

    @Test
    void restoreOfExitedEmployeeSkipsSeatGate() {
        Employee e = employee("emp-1", "EXITED");
        e.setDeletedAt(java.time.Instant.now());
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNotNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(e));
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1")).thenReturn(Optional.empty());
        com.workzenhr.platform.tenant.TenantSeatUsagePort seats =
                mock(com.workzenhr.platform.tenant.TenantSeatUsagePort.class);
        EmployeeLifecycleServiceImpl withSeats = new EmployeeLifecycleServiceImpl(
                employeeRepository, eventRepository, mock(DepartmentRepository.class),
                mock(DesignationRepository.class), tenantUserRepository, sessionRepository,
                passwordHasher, seats);

        withSeats.restoreEmployee(CTX, "emp-1");

        verify(seats, never()).assertSeatAvailableInTx(any(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void restoreWithoutSnapshotDefaultsLoginToActive() {
        Employee e = employee("emp-1", "ACTIVE");
        e.setDeletedAt(java.time.Instant.now());
        e.setLoginStatusBeforeDelete(null);
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNotNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(e));
        TenantUser user = login("emp-1", "tenant-1", "DISABLED");
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1")).thenReturn(Optional.of(user));

        service.restoreEmployee(CTX, "emp-1");

        assertEquals("ACTIVE", user.getStatus());
    }

    @Test
    void restoreOnlyRevokesNothingAndStaysTenantScoped() {
        Employee e = employee("emp-1", "ACTIVE");
        e.setDeletedAt(java.time.Instant.now());
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNotNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(e));
        TenantUser foreign = login("emp-1", "tenant-2", "DISABLED");
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1")).thenReturn(Optional.of(foreign));

        service.restoreEmployee(CTX, "emp-1");

        assertEquals("DISABLED", foreign.getStatus());
        verify(tenantUserRepository, never()).save(any(TenantUser.class));
    }

    @Test
    void deactivateDisablesLoginWithoutChangingEmploymentStatus() {
        Employee e = employee("emp-1", "ACTIVE");
        stubFound(e);
        TenantUser user = login("emp-1", "tenant-1", "ACTIVE");
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1")).thenReturn(Optional.of(user));
        Session live = session("tenant-1");
        when(sessionRepository.findByUserTypeAndUserIdAndRevokedAtIsNull("TENANT", "user-1"))
                .thenReturn(List.of(live));

        service.updateEmployeeStatus(CTX, "emp-1", new EmployeeStatusActionRequest("deactivate", null));

        assertEquals("ACTIVE", e.getEmploymentStatus(), "deactivate is login-only in TS");
        assertEquals("DISABLED", user.getStatus());
        assertNotNull(live.getRevokedAt());
    }

    @Test
    void deactivateRejectedForExitedEmployee() {
        stubFound(employee("emp-1", "EXITED"));

        assertThrows(BusinessException.class,
                () -> service.updateEmployeeStatus(CTX, "emp-1", new EmployeeStatusActionRequest("deactivate", null)));
        verify(tenantUserRepository, never()).save(any(TenantUser.class));
    }

    // ---------------------------------------------------------------- rank guard

    private static EmployeeActorContext actor(String role) {
        return new EmployeeActorContext("tenant-1", "hr@example.com", role, "user-9", "emp-actor", List.of());
    }

    @Test
    void exitRejectsWhenTargetLoginOutranksActor() {
        Employee e = employee("emp-1", "ACTIVE");
        stubFound(e);
        TenantUser owner = login("emp-1", "tenant-1", "ACTIVE");
        owner.setRole("OWNER");
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1")).thenReturn(Optional.of(owner));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.updateEmployeeStatus(
                actor("HR_ADMIN"), "emp-1", new EmployeeStatusActionRequest("exit", "2026-02-01")));

        assertEquals(403, ex.status());
        assertEquals("ACTIVE", e.getEmploymentStatus());
        verify(tenantUserRepository, never()).save(any(TenantUser.class));
    }

    @Test
    void exitRejectsWhenTargetRoleEqualsActorRole() {
        stubFound(employee("emp-1", "ACTIVE"));
        TenantUser peer = login("emp-1", "tenant-1", "ACTIVE");
        peer.setRole("HR_ADMIN");
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1")).thenReturn(Optional.of(peer));

        assertThrows(BusinessException.class, () -> service.updateEmployeeStatus(
                actor("HR_ADMIN"), "emp-1", new EmployeeStatusActionRequest("exit", "2026-02-01")));
        verify(tenantUserRepository, never()).save(any(TenantUser.class));
    }

    @Test
    void ownerMayExitAnotherOwner() {
        Employee e = employee("emp-1", "ACTIVE");
        stubFound(e);
        TenantUser owner = login("emp-1", "tenant-1", "ACTIVE");
        owner.setRole("OWNER");
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1")).thenReturn(Optional.of(owner));

        service.updateEmployeeStatus(actor("OWNER"), "emp-1", new EmployeeStatusActionRequest("exit", "2026-02-01"));

        assertEquals("EXITED", e.getEmploymentStatus());
        assertEquals("DISABLED", owner.getStatus());
    }

    @Test
    void resetPasswordRejectsWhenTargetOutranksActor() {
        stubFound(employee("emp-1", "ACTIVE"));
        TenantUser peer = login("emp-1", "tenant-1", "ACTIVE");
        peer.setRole("HR_ADMIN");
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1")).thenReturn(Optional.of(peer));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.resetEmployeePassword(actor("HR_MANAGER"), "emp-1"));

        assertEquals(403, ex.status());
        verify(tenantUserRepository, never()).save(any(TenantUser.class));
        verifyNoInteractions(passwordHasher);
    }

    @Test
    void deleteRejectsWhenTargetLoginOutranksActor() {
        Employee e = employee("emp-1", "ACTIVE");
        stubFound(e);
        TenantUser owner = login("emp-1", "tenant-1", "ACTIVE");
        owner.setRole("OWNER");
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1")).thenReturn(Optional.of(owner));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.deleteEmployee(actor("HR_ADMIN"), "emp-1"));

        assertEquals(403, ex.status());
        assertNull(e.getDeletedAt(), "a blocked delete must not soft-delete the record");
        assertEquals("ACTIVE", owner.getStatus());
        verify(employeeRepository, never()).save(any(Employee.class));
        verify(tenantUserRepository, never()).save(any(TenantUser.class));
    }

    @Test
    void restoreRejectsWhenTargetLoginOutranksActor() {
        Employee e = employee("emp-1", "ACTIVE");
        e.setDeletedAt(java.time.Instant.now());
        e.setLoginStatusBeforeDelete("ACTIVE");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNotNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(e));
        TenantUser owner = login("emp-1", "tenant-1", "DISABLED");
        owner.setRole("OWNER");
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1")).thenReturn(Optional.of(owner));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.restoreEmployee(actor("HR_MANAGER"), "emp-1"));

        assertEquals(403, ex.status());
        assertNotNull(e.getDeletedAt(), "a blocked restore must not revive the record");
        assertEquals("DISABLED", owner.getStatus());
        verify(employeeRepository, never()).save(any(Employee.class));
    }

    @Test
    void deleteAllowsActingOnALowerRankedLogin() {
        Employee e = employee("emp-1", "ACTIVE");
        stubFound(e);
        TenantUser employeeLogin = login("emp-1", "tenant-1", "ACTIVE");
        employeeLogin.setRole("EMPLOYEE");
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1"))
                .thenReturn(Optional.of(employeeLogin));

        service.deleteEmployee(actor("HR_ADMIN"), "emp-1");

        assertNotNull(e.getDeletedAt());
        assertEquals("DISABLED", employeeLogin.getStatus());
    }

    @Test
    void restoreAllowsActingOnALowerRankedLogin() {
        Employee e = employee("emp-1", "ACTIVE");
        e.setDeletedAt(java.time.Instant.now());
        e.setLoginStatusBeforeDelete("ACTIVE");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNotNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(e));
        TenantUser employeeLogin = login("emp-1", "tenant-1", "DISABLED");
        employeeLogin.setRole("EMPLOYEE");
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1"))
                .thenReturn(Optional.of(employeeLogin));

        service.restoreEmployee(actor("HR_ADMIN"), "emp-1");

        assertNull(e.getDeletedAt());
        assertEquals("ACTIVE", employeeLogin.getStatus());
    }
}
