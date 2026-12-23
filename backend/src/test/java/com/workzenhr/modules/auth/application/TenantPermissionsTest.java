package com.workzenhr.modules.auth.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class TenantPermissionsTest {

    @Test
    void ownerHoldsWildcard() {
        assertEquals(List.of("*"), TenantPermissions.resolve("OWNER"));
    }

    @Test
    void employeeAndUnknownRolesDegradeToEmployeeSet() {
        assertTrue(TenantPermissions.resolve("EMPLOYEE").contains("ess:access"));
        assertEquals(TenantPermissions.resolve("EMPLOYEE"), TenantPermissions.resolve("NOPE"));
        assertEquals(TenantPermissions.resolve("EMPLOYEE"), TenantPermissions.resolve(null));
        assertFalse(TenantPermissions.resolve("EMPLOYEE").contains("payroll:approve"));
    }

    @Test
    void hrAdminHasRolesManageStyleGrants() {
        List<String> perms = TenantPermissions.resolve("HR_ADMIN");
        assertTrue(perms.contains("employees:read_salary"));
        assertTrue(perms.contains("payroll:approve"));
        assertFalse(perms.contains("*"));
    }

    @Test
    void customRoleAddsExtrasWithoutWildcard() {
        List<String> resolved = TenantPermissions.resolve("CUSTOM",
                List.of("payroll:approve", "*", "payroll:approve", " reports:read ", " "));
        assertEquals(List.of("ess:access", "announcements:read", "payroll:approve", "reports:read"), resolved);
    }

    @Test
    void parseStoredPermissionsExtractsStringsAndDedupes() {
        assertEquals(List.of("leave:approve", "reports:read"),
                TenantPermissions.parseStoredPermissions("[\"leave:approve\", \"reports:read\", \"leave:approve\"]"));
        assertEquals(List.of("x"), TenantPermissions.parseStoredPermissions("[1, \"x\", true, null]"));
    }

    @Test
    void parseStoredPermissionsDegradesOnMalformedInput() {
        assertEquals(List.of(), TenantPermissions.parseStoredPermissions(null));
        assertEquals(List.of(), TenantPermissions.parseStoredPermissions(" "));
        assertEquals(List.of(), TenantPermissions.parseStoredPermissions("not json"));
        assertEquals(List.of(), TenantPermissions.parseStoredPermissions("[\"unterminated"));
        assertEquals(List.of(), TenantPermissions.parseStoredPermissions("{\"a\":1}"));
    }

    @Test
    void billingManageIsOwnerOnlyByDefault() {
        // OWNER holds the wildcard, which covers every permission including billing.
        assertTrue(TenantPermissions.resolve("OWNER").contains("*"));
        assertFalse(TenantPermissions.resolve("HR_ADMIN").contains(TenantPermissions.BILLING_MANAGE));
        assertFalse(TenantPermissions.resolve("HR_MANAGER").contains(TenantPermissions.BILLING_MANAGE));
        // A custom role can be granted it explicitly (v2 path, no code change).
        assertTrue(TenantPermissions.resolve("CUSTOM", List.of("billing:manage"))
                .contains("billing:manage"));
    }

    @Test
    void hrExecutiveHasAnExplicitOperationalSet() {
        List<String> perms = TenantPermissions.resolve("HR_EXECUTIVE");

        assertNotEquals(TenantPermissions.resolve("EMPLOYEE"), perms);
        assertTrue(perms.containsAll(List.of("reports:read", "payroll:read_all",
                "leave:approve", "attendance:approve_wfh", "approvals:manage", "employees:read")));
        // No payroll approval/processing and no settings management.
        assertFalse(perms.contains("payroll:approve"));
        assertFalse(perms.contains("payroll:process"));
        assertFalse(perms.contains("settings:manage"));
        assertFalse(perms.contains("*"));
    }

    @Test
    void platformRoleRankOrdering() {
        assertTrue(TenantPermissions.platformRoleRank("SUPER_ADMIN")
                > TenantPermissions.platformRoleRank("OPERATIONS"));
        assertTrue(TenantPermissions.platformRoleRank("OPERATIONS")
                > TenantPermissions.platformRoleRank("SUPPORT"));
        assertEquals(0, TenantPermissions.platformRoleRank("UNKNOWN"));
        assertEquals(0, TenantPermissions.platformRoleRank(null));
    }
}
