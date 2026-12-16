package com.workzenhr.modules.auth.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.auth.domain.TenantRole;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.TenantRoleRepository;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import com.workzenhr.platform.tenant.TenantAuditPort;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Role administration rules (port of the TS roles routes): catalog validity,
 * grant ceiling, unique names, role-in-use delete, OWNER-only member changes,
 * self-change and last-owner guards, and audit writes.
 */
class RoleServiceImplTest {

    private static final String TENANT = "tenant-1";

    private TenantRoleRepository roleRepository;
    private TenantUserRepository userRepository;
    private EmployeeDirectoryPort employeeDirectoryPort;
    private TenantAuditPort auditPort;
    private RoleServiceImpl service;

    @BeforeEach
    void setUp() {
        roleRepository = mock(TenantRoleRepository.class);
        userRepository = mock(TenantUserRepository.class);
        employeeDirectoryPort = mock(EmployeeDirectoryPort.class);
        auditPort = mock(TenantAuditPort.class);
        service = new RoleServiceImpl(roleRepository, userRepository, employeeDirectoryPort, auditPort);
    }

    // ------------------------------------------------------------------ reads

    @Test
    void listRolesReturnsDefaultsCustomRolesAndMembers() {
        TenantRole custom = role("role-1", "Payroll Viewer", "[\"payroll:read_all\"]");
        when(roleRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(TENANT))
                .thenReturn(List.of(custom));

        TenantUser member = user("user-1", "EMP-1");
        member.setRole("CUSTOM");
        member.setCustomRoleId("role-1");
        when(userRepository.findByTenantIdAndDeletedAtIsNullOrderByCreatedAtAsc(TENANT))
                .thenReturn(List.of(member));
        when(employeeDirectoryPort.summariesById(eq(TENANT), any()))
                .thenReturn(Map.of("EMP-1", new EmployeeDirectoryPort.EmployeeSummary(
                        "EMP-1", "Asha Verma", "WZ-001")));

        RolesResponse response = service.listRoles(owner());

        assertEquals(8, response.defaults().size());
        assertEquals("OWNER", response.defaults().get(0).role());
        assertEquals("Organization Owner", response.defaults().get(0).label());
        assertEquals(List.of("*"), response.defaults().get(0).permissions());
        assertEquals(1, response.custom().size());
        assertEquals(List.of("payroll:read_all"), response.custom().get(0).permissions());
        assertEquals(1, response.members().size());
        assertEquals("Asha Verma", response.members().get(0).employeeName());
        assertEquals("Payroll Viewer", response.members().get(0).customRoleName());
    }

    @Test
    void listRolesRejectsActorWithoutTenant() {
        CurrentUser noTenant = new CurrentUser("u", null, "a@b.c", "A", "EMPLOYEE", "ACTIVE",
                null, false, List.of("ess:access"), SessionScope.TENANT);
        BusinessException failure = assertThrows(BusinessException.class,
                () -> service.listRoles(noTenant));
        assertEquals(401, failure.status());
    }

    // ---------------------------------------------------------------- writes

    @Test
    void createRolePersistsCatalogPermissionsAndAudits() {
        when(roleRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(TENANT))
                .thenReturn(List.of());
        when(roleRepository.save(any(TenantRole.class))).thenAnswer(invocation -> {
            TenantRole saved = invocation.getArgument(0);
            saved.setId("role-new");
            return saved;
        });

        RoleResponse response = service.createRole(owner(),
                new CreateRoleRequest("  Payroll Viewer  ", "Read-only payroll",
                        List.of("payroll:read_all", "employees:read", "payroll:read_all")));

        assertEquals("role-new", response.role().id());
        assertEquals("Payroll Viewer", response.role().name());
        assertEquals(List.of("payroll:read_all", "employees:read"), response.role().permissions());
        verify(roleRepository).save(any(TenantRole.class));
        verify(auditPort).write(eq(TENANT), eq("owner@acme.test"), eq("OWNER"),
                eq("role.created"), eq("TENANT_ROLE"), eq("role-new"), anyString(), anyString());
    }

    @Test
    void createRoleRejectsUnknownPermission() {
        BusinessException failure = assertThrows(BusinessException.class,
                () -> service.createRole(owner(),
                        new CreateRoleRequest("Auditor", null, List.of("employees:delete"))));
        assertEquals(400, failure.status());
        verify(roleRepository, never()).save(any());
    }

    @Test
    void createRoleRejectsWildcard() {
        BusinessException failure = assertThrows(BusinessException.class,
                () -> service.createRole(owner(),
                        new CreateRoleRequest("Auditor", null, List.of("*"))));
        assertEquals(403, failure.status());
    }

    @Test
    void nonOwnerCannotGrantPermissionsTheyDoNotHold() {
        CurrentUser hrManager = new CurrentUser("user-2", TENANT, "hr@acme.test", "HR",
                "HR_MANAGER", "ACTIVE", null, false,
                List.of("employees:read", "leave:approve"), SessionScope.TENANT);

        BusinessException failure = assertThrows(BusinessException.class,
                () -> service.createRole(hrManager,
                        new CreateRoleRequest("Mini Payroll", null,
                                List.of("employees:read", "payroll:process"))));
        assertEquals(403, failure.status());
        assertTrue(failure.getMessage().contains("only grant permissions you hold"));
    }

    @Test
    void duplicateNameIsRejected() {
        when(roleRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(TENANT))
                .thenReturn(List.of(role("role-1", "HR Viewer", "[\"employees:read\"]")));

        BusinessException failure = assertThrows(BusinessException.class,
                () -> service.createRole(owner(),
                        new CreateRoleRequest("hr viewer", null, List.of("employees:read"))));
        assertEquals(409, failure.status());
    }

    @Test
    void updateRoleNullFieldsKeepExistingValues() {
        TenantRole existing = role("role-1", "HR Viewer",
                "[\"employees:read\",\"documents:read_all\"]");
        when(roleRepository.findByIdAndTenantIdAndDeletedAtIsNull("role-1", TENANT))
                .thenReturn(Optional.of(existing));
        when(roleRepository.save(any(TenantRole.class))).thenAnswer(inv -> inv.getArgument(0));

        RoleResponse response = service.updateRole(owner(), "role-1",
                new UpdateRoleRequest(null, null, null));

        assertEquals("HR Viewer", response.role().name());
        assertEquals(List.of("employees:read", "documents:read_all"), response.role().permissions());
    }

    @Test
    void updateRoleClearsDescriptionWhenBlank() {
        TenantRole existing = role("role-1", "HR Viewer", "[\"employees:read\"]");
        existing.setDescription("Old description");
        when(roleRepository.findByIdAndTenantIdAndDeletedAtIsNull("role-1", TENANT))
                .thenReturn(Optional.of(existing));
        when(roleRepository.save(any(TenantRole.class))).thenAnswer(inv -> inv.getArgument(0));

        RoleResponse response = service.updateRole(owner(), "role-1",
                new UpdateRoleRequest(null, "  ", null));

        assertEquals(null, response.role().description());
    }

    @Test
    void nonOwnerCannotEditTheirOwnCustomRole() {
        TenantRole own = role("role-1", "Team Readonly", "[\"employees:read\"]");
        when(roleRepository.findByIdAndTenantIdAndDeletedAtIsNull("role-1", TENANT))
                .thenReturn(Optional.of(own));
        when(userRepository.findByIdAndTenantIdAndDeletedAtIsNull("user-3", TENANT))
                .thenReturn(Optional.of(customMember("user-3", "role-1")));
        CurrentUser customActor = new CurrentUser("user-3", TENANT, "tl@acme.test", "TL",
                "CUSTOM", "ACTIVE", null, false,
                List.of("ess:access", "employees:read"), SessionScope.TENANT);

        BusinessException failure = assertThrows(BusinessException.class,
                () -> service.updateRole(customActor, "role-1",
                        new UpdateRoleRequest(null, null, List.of("employees:read", "payroll:process"))));
        assertEquals(403, failure.status());
    }

    @Test
    void deleteRoleBlockedWhileAssigned() {
        when(roleRepository.findByIdAndTenantIdAndDeletedAtIsNull("role-1", TENANT))
                .thenReturn(Optional.of(role("role-1", "HR Viewer", "[\"employees:read\"]")));
        when(userRepository.countByTenantIdAndCustomRoleIdAndDeletedAtIsNull(TENANT, "role-1"))
                .thenReturn(2L);

        BusinessException failure = assertThrows(BusinessException.class,
                () -> service.deleteRole(owner(), "role-1"));
        assertEquals(409, failure.status());
        verify(roleRepository, never()).save(any());
    }

    @Test
    void deleteRoleSoftDeletesAndAudits() {
        TenantRole existing = role("role-1", "HR Viewer", "[\"employees:read\"]");
        when(roleRepository.findByIdAndTenantIdAndDeletedAtIsNull("role-1", TENANT))
                .thenReturn(Optional.of(existing));
        when(userRepository.countByTenantIdAndCustomRoleIdAndDeletedAtIsNull(TENANT, "role-1"))
                .thenReturn(0L);
        when(roleRepository.save(any(TenantRole.class))).thenAnswer(inv -> inv.getArgument(0));

        DeleteRoleResponse response = service.deleteRole(owner(), "role-1");

        assertTrue(response.ok());
        assertNotNull(existing.getDeletedAt());
        verify(auditPort).write(eq(TENANT), anyString(), any(), eq("role.deleted"),
                eq("TENANT_ROLE"), eq("role-1"), anyString(), isNull());
    }

    @Test
    void changeMemberRoleRequiresOwner() {
        CurrentUser hrAdmin = new CurrentUser("user-2", TENANT, "hr@acme.test", "HR",
                "HR_ADMIN", "ACTIVE", null, false,
                List.of("employees:read", "roles:manage"), SessionScope.TENANT);

        BusinessException failure = assertThrows(BusinessException.class,
                () -> service.changeMemberRole(hrAdmin, "user-4",
                        new MemberRoleChangeRequest("EMPLOYEE", null)));
        assertEquals(403, failure.status());
    }

    @Test
    void changeMemberRoleRejectsSelfChange() {
        BusinessException failure = assertThrows(BusinessException.class,
                () -> service.changeMemberRole(owner(), "user-owner",
                        new MemberRoleChangeRequest("EMPLOYEE", null)));
        assertEquals(403, failure.status());
    }

    @Test
    void changeMemberRoleProtectsLastOwner() {
        TenantUser lastOwner = user("user-5", null);
        lastOwner.setRole("OWNER");
        when(userRepository.findByIdAndTenantIdAndDeletedAtIsNull("user-5", TENANT))
                .thenReturn(Optional.of(lastOwner));
        when(userRepository.countByTenantIdAndRoleAndStatusNotAndIdNotAndDeletedAtIsNull(
                TENANT, "OWNER", "DISABLED", "user-5")).thenReturn(0L);

        BusinessException failure = assertThrows(BusinessException.class,
                () -> service.changeMemberRole(owner(), "user-5",
                        new MemberRoleChangeRequest("EMPLOYEE", null)));
        assertEquals(409, failure.status());
        verify(userRepository, never()).save(any());
    }

    @Test
    void changeMemberRoleAssignsCustomRole() {
        TenantUser member = user("user-6", null);
        when(userRepository.findByIdAndTenantIdAndDeletedAtIsNull("user-6", TENANT))
                .thenReturn(Optional.of(member));
        TenantRole custom = role("role-9", "Finance Viewer", "[\"payroll:read_all\"]");
        when(roleRepository.findByIdAndTenantIdAndDeletedAtIsNull("role-9", TENANT))
                .thenReturn(Optional.of(custom));
        when(userRepository.save(any(TenantUser.class))).thenAnswer(inv -> inv.getArgument(0));

        MemberRoleChangeResponse response = service.changeMemberRole(owner(), "user-6",
                new MemberRoleChangeRequest(null, "role-9"));

        assertEquals("CUSTOM", response.member().role());
        assertEquals("role-9", response.member().customRoleId());
        assertEquals("Finance Viewer", response.member().customRoleName());
        verify(auditPort).write(eq(TENANT), anyString(), eq("OWNER"), eq("member.role_changed"),
                eq("TENANT_USER"), eq("user-6"), anyString(), isNull());
    }

    @Test
    void changeMemberRoleRejectsUnknownDefaultRole() {
        when(userRepository.findByIdAndTenantIdAndDeletedAtIsNull("user-6", TENANT))
                .thenReturn(Optional.of(user("user-6", null)));

        BusinessException failure = assertThrows(BusinessException.class,
                () -> service.changeMemberRole(owner(), "user-6",
                        new MemberRoleChangeRequest("GOD_MODE", null)));
        assertEquals(400, failure.status());
    }

    @Test
    void permissionJsonRoundTripsThroughTheParser() {
        List<String> permissions = List.of("employees:read", "leave:approve", "polls:vote");
        assertEquals(permissions,
                TenantPermissions.parseStoredPermissions(RoleServiceImpl.toJsonArray(permissions)));
        assertEquals(List.of(), TenantPermissions.parseStoredPermissions(RoleServiceImpl.toJsonArray(List.of())));
    }

    @Test
    void defaultRolesExposeManageDevicesToHrRoles() {
        assertTrue(TenantPermissions.resolve("HR_ADMIN").contains("attendance:manage_devices"));
        assertTrue(TenantPermissions.resolve("HR_MANAGER").contains("attendance:manage_devices"));
        assertTrue(TenantPermissions.resolve("PAYROLL_ADMIN").contains("payroll:process"));
    }

    // --------------------------------------------------------------- fixtures

    private static CurrentUser owner() {
        return new CurrentUser("user-owner", TENANT, "owner@acme.test", "Owner", "OWNER",
                "ACTIVE", null, false, List.of("*"), SessionScope.TENANT);
    }

    private static TenantRole role(String id, String name, String permissionsJson) {
        TenantRole role = new TenantRole();
        role.setId(id);
        role.setTenantId(TENANT);
        role.setName(name);
        role.setPermissions(permissionsJson);
        role.setCreatedAt(LocalDateTime.now());
        role.setUpdatedAt(LocalDateTime.now());
        return role;
    }

    private static TenantUser user(String id, String employeeId) {
        TenantUser user = new TenantUser();
        user.setId(id);
        user.setTenantId(TENANT);
        user.setEmail(id + "@acme.test");
        user.setPasswordHash("x");
        user.setRole("EMPLOYEE");
        user.setStatus("ACTIVE");
        user.setEmployeeId(employeeId);
        user.setCreatedAt(LocalDateTime.now());
        return user;
    }

    private static TenantUser customMember(String id, String customRoleId) {
        TenantUser user = user(id, null);
        user.setRole("CUSTOM");
        user.setCustomRoleId(customRoleId);
        return user;
    }
}
