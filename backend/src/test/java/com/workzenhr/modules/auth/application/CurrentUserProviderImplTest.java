package com.workzenhr.modules.auth.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.common.BusinessException;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class CurrentUserProviderImplTest {

    private final CurrentUserProviderImpl provider = new CurrentUserProviderImpl();

    @AfterEach
    void clearHolder() {
        SessionContextHolder.clear();
    }

    private static CurrentUser tenantUser(List<String> permissions, boolean mustChange, String employeeId) {
        return new CurrentUser("u1", "t1", "a@b.com", "a", "EMPLOYEE", "ACTIVE",
                employeeId, mustChange, permissions, SessionScope.TENANT);
    }

    private static CurrentUser platformUser(String role) {
        return new CurrentUser("p1", null, "op@b.com", "Op", role, "ACTIVE",
                null, false, List.of(), SessionScope.PLATFORM);
    }

    @Test
    void unauthenticatedRequireThrows() {
        assertThrows(BusinessException.class, provider::requireTenantUser);
        assertThrows(BusinessException.class, provider::requirePlatformUser);
        assertThrows(BusinessException.class, provider::requireEmployeeId);
        assertTrue(provider.currentTenantUser().isEmpty());
        assertTrue(provider.currentTenantId().isEmpty());
        assertTrue(provider.currentPermissions().isEmpty());
        assertFalse(provider.hasPermission("ess:access"));
    }

    @Test
    void tenantScopeDoesNotResolveAsPlatform() {
        SessionContextHolder.set(tenantUser(List.of("ess:access"), false, "e1"), "s1");
        assertTrue(provider.currentTenantUser().isPresent());
        assertTrue(provider.currentPlatformUser().isEmpty());
        assertThrows(BusinessException.class, provider::requirePlatformUser);
        assertEquals("t1", provider.currentTenantId().orElseThrow());
    }

    @Test
    void mustChangePasswordBlocksRequireButNotCurrent() {
        SessionContextHolder.set(tenantUser(List.of("ess:access"), true, "e1"), "s1");
        assertTrue(provider.currentTenantUser().isPresent());
        assertThrows(BusinessException.class, provider::requireTenantUser);
        assertThrows(BusinessException.class, () -> provider.requireTenantUser("ess:access"));
    }

    @Test
    void permissionAllowDenyAndWildcard() {
        SessionContextHolder.set(tenantUser(List.of("ess:access"), false, null), "s1");
        assertEquals("u1", provider.requireTenantUser("ess:access").userId());
        assertThrows(BusinessException.class, () -> provider.requireTenantUser("payroll:approve"));
        assertTrue(provider.hasPermission("ess:access"));
        assertFalse(provider.hasPermission("payroll:approve"));

        SessionContextHolder.set(tenantUser(List.of("*"), false, null), "s1");
        assertEquals("u1", provider.requireTenantUser("payroll:approve").userId());
        assertTrue(provider.hasPermission("anything:at-all"));
    }

    @Test
    void platformMinRoleRankEnforced() {
        SessionContextHolder.set(platformUser("SUPPORT"), "s1");
        assertEquals("p1", provider.requirePlatformUser("SUPPORT").userId());
        assertThrows(BusinessException.class, () -> provider.requirePlatformUser("OPERATIONS"));
        assertThrows(BusinessException.class, () -> provider.requirePlatformUser("SUPER_ADMIN"));

        SessionContextHolder.set(platformUser("SUPER_ADMIN"), "s1");
        assertEquals("p1", provider.requirePlatformUser("OPERATIONS").userId());
    }

    @Test
    void requireEmployeeIdLinkedAndUnlinked() {
        SessionContextHolder.set(tenantUser(List.of("ess:access"), false, "emp-9"), "s1");
        assertEquals("emp-9", provider.requireEmployeeId());

        SessionContextHolder.set(tenantUser(List.of("ess:access"), false, null), "s1");
        assertThrows(BusinessException.class, provider::requireEmployeeId);
    }
}
