package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.application.PasswordHasher;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Login provisioning (Wave BK follow-up): guards mirror the employee-create
 * login path — in-tenant employee (404), no live login yet (409), password
 * strength + role resolution + rank via {@link EmployeeLoginRules}.
 */
class EmployeeLoginProvisioningServiceTest {

    private static final String TENANT = "tenant-1";
    private static final String EMPLOYEE_ID = "emp-1";

    private static final EmployeeActorContext HR_ADMIN_CTX = new EmployeeActorContext(
            TENANT, "hr@example.com", "HR_ADMIN", "user-1", null, List.of("employees:write"));

    private EmployeeRepository employeeRepository;
    private TenantUserRepository tenantUserRepository;
    private PasswordHasher passwordHasher;
    private EmployeeLoginProvisioningService service;

    @BeforeEach
    void setUp() {
        employeeRepository = mock(EmployeeRepository.class);
        tenantUserRepository = mock(TenantUserRepository.class);
        passwordHasher = mock(PasswordHasher.class);
        service = new EmployeeLoginProvisioningService(employeeRepository, tenantUserRepository, passwordHasher);

        when(passwordHasher.hash(any())).thenAnswer(invocation -> "bcrypt(" + invocation.getArgument(0) + ")");
        when(tenantUserRepository.save(any(TenantUser.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        Employee employee = new Employee();
        employee.setId(EMPLOYEE_ID);
        employee.setTenantId(TENANT);
        employee.setEmail("Asha@Example.com");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq(EMPLOYEE_ID), eq(TENANT)))
                .thenReturn(Optional.of(employee));
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull(any())).thenReturn(Optional.empty());
        when(tenantUserRepository.findByTenantIdAndEmailAndDeletedAtIsNull(any(), any()))
                .thenReturn(Optional.empty());
    }

    @Test
    void happyPathSavesHashedTenantUserWithResolvedRoleAndReturnsMaskedResponse() {
        EmployeeLoginProvisionResponse response = service.provisionLogin(HR_ADMIN_CTX, EMPLOYEE_ID,
                new EmployeeLoginProvisionRequest("Secret123", "HR_MANAGER"));

        ArgumentCaptor<TenantUser> captor = ArgumentCaptor.forClass(TenantUser.class);
        verify(tenantUserRepository).save(captor.capture());
        TenantUser user = captor.getValue();
        assertEquals(TENANT, user.getTenantId());
        assertEquals("asha@example.com", user.getEmail(), "employee email is normalised like employee create");
        assertEquals(EMPLOYEE_ID, user.getEmployeeId(), "login must link to the existing employee");
        assertEquals("HR_MANAGER", user.getRole());
        assertEquals("ACTIVE", user.getStatus());
        assertEquals(Boolean.FALSE, user.getMustChangePassword());
        assertEquals(Boolean.TRUE, user.getEmailVerified());
        assertEquals("bcrypt(Secret123)", user.getPasswordHash(), "only the hash is stored");

        assertEquals(EMPLOYEE_ID, response.employeeId());
        assertEquals("asha@example.com", response.email());
        assertEquals("HR_MANAGER", response.role());
        assertEquals("ACTIVE", response.status());
        assertFalse(response.toString().contains("Secret123"), "response must never carry the password");
        assertFalse(response.toString().contains("bcrypt"), "response must never carry the hash");
    }

    @Test
    void roleDefaultsToEmployeeWhenOmitted() {
        EmployeeLoginProvisionResponse response = service.provisionLogin(HR_ADMIN_CTX, EMPLOYEE_ID,
                new EmployeeLoginProvisionRequest("Secret123", null));

        ArgumentCaptor<TenantUser> captor = ArgumentCaptor.forClass(TenantUser.class);
        verify(tenantUserRepository).save(captor.capture());
        assertEquals("EMPLOYEE", captor.getValue().getRole());
        assertEquals("EMPLOYEE", response.role());
    }

    @Test
    void alreadyHasLiveLoginIsConflict409() {
        TenantUser existing = new TenantUser();
        existing.setId("tu-existing");
        existing.setTenantId(TENANT);
        existing.setEmployeeId(EMPLOYEE_ID);
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull(EMPLOYEE_ID))
                .thenReturn(Optional.of(existing));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.provisionLogin(HR_ADMIN_CTX, EMPLOYEE_ID,
                        new EmployeeLoginProvisionRequest("Secret123", "EMPLOYEE")));

        assertEquals(409, ex.status());
        assertEquals(ErrorCodes.CONFLICT, ex.errorCode());
        assertTrue(ex.getMessage().contains("already exists"));
        verify(tenantUserRepository, never()).save(any(TenantUser.class));
        verify(passwordHasher, never()).hash(any());
    }

    @Test
    void weakPasswordIsRejectedByStrengthRules() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.provisionLogin(HR_ADMIN_CTX, EMPLOYEE_ID,
                        new EmployeeLoginProvisionRequest("abc", "EMPLOYEE")));

        // EmployeeLoginRules.requireLoginPassword uses the legacy message-only
        // constructor: status 400, no stable code (same contract as create).
        assertEquals(400, ex.status());
        assertTrue(ex.getMessage().contains("8 characters"));
        verify(tenantUserRepository, never()).save(any(TenantUser.class));
    }

    @Test
    void roleAtOrAboveActorRankIsRejected() {
        EmployeeActorContext hrManagerCtx = new EmployeeActorContext(
                TENANT, "hm@example.com", "HR_MANAGER", "user-2", null, List.of("employees:write"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.provisionLogin(hrManagerCtx, EMPLOYEE_ID,
                        new EmployeeLoginProvisionRequest("Secret123", "HR_ADMIN")));

        assertTrue(ex.getMessage().contains("equal to or above"));
        verify(tenantUserRepository, never()).save(any(TenantUser.class));
    }

    @Test
    void foreignTenantEmployeeIsNotFound404() {
        // Unstubbed in-tenant lookup reads empty -> the stable NOT_FOUND 404;
        // the login-existence check is never reached for a foreign id.
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.provisionLogin(HR_ADMIN_CTX, "emp-other-tenant",
                        new EmployeeLoginProvisionRequest("Secret123", "EMPLOYEE")));

        assertEquals(404, ex.status());
        assertEquals(ErrorCodes.NOT_FOUND, ex.errorCode());
        assertTrue(ex.getMessage().contains("Employee not found"));
        verify(tenantUserRepository, never()).findByEmployeeIdAndDeletedAtIsNull(any());
        verify(tenantUserRepository, never()).save(any(TenantUser.class));
    }

    @Test
    void duplicateLoginEmailInTenantIsConflict409() {
        TenantUser existing = new TenantUser();
        existing.setId("tu-other");
        existing.setTenantId(TENANT);
        existing.setEmail("asha@example.com");
        when(tenantUserRepository.findByTenantIdAndEmailAndDeletedAtIsNull(eq(TENANT), eq("asha@example.com")))
                .thenReturn(Optional.of(existing));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.provisionLogin(HR_ADMIN_CTX, EMPLOYEE_ID,
                        new EmployeeLoginProvisionRequest("Secret123", "EMPLOYEE")));

        assertEquals(409, ex.status());
        assertEquals(ErrorCodes.CONFLICT, ex.errorCode());
        assertTrue(ex.getMessage().contains("already exists"));
        verify(tenantUserRepository, never()).save(any(TenantUser.class));
    }
}
