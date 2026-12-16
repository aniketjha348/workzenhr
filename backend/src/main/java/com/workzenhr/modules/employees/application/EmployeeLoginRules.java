package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.application.PasswordHasher;
import com.workzenhr.modules.auth.domain.TenantUser;

import java.time.LocalDateTime;
import java.util.Set;

/**
 * Pure login rules shared by the employee create/patch paths: password
 * strength, assignable login roles, the TS {@code ROLE_RANK} hierarchy, and
 * the auth-owned login-row build. The duplicate-login lookup and every
 * save stay in the facade, inside its transaction. Not a Spring bean: no
 * proxy, no transaction boundary of its own.
 */
final class EmployeeLoginRules {

    /** Roles assignable when creating an employee login (TS {@code LOGIN_ROLES} in employee-form-utils). */
    private static final Set<String> LOGIN_ROLES = Set.of(
            "EMPLOYEE", "HR_ADMIN", "HR_MANAGER", "DEPT_MANAGER", "TEAM_LEAD", "PAYROLL_ADMIN", "RECRUITER");

    /** Default login role when the request omits one — matches the TS form default. */
    private static final String DEFAULT_LOGIN_ROLE = "EMPLOYEE";

    private EmployeeLoginRules() {
    }

    /** Login password: TS form and signup both require 8+ chars with letters and digits. */
    static void requireLoginPassword(String password) {
        boolean hasLetter = false;
        boolean hasDigit = false;
        if (password != null) {
            for (int i = 0; i < password.length(); i++) {
                char c = password.charAt(i);
                if (Character.isLetter(c)) {
                    hasLetter = true;
                } else if (Character.isDigit(c)) {
                    hasDigit = true;
                }
            }
        }
        if (password == null || password.length() < 8 || !hasLetter || !hasDigit) {
            throw new BusinessException("Login password must be at least 8 characters and contain letters and numbers.");
        }
    }

    static String resolveLoginRole(String requested) {
        String role = EmployeeMappingSupport.blankToNull(requested);
        if (role == null) {
            return DEFAULT_LOGIN_ROLE;
        }
        if (!LOGIN_ROLES.contains(role)) {
            throw new BusinessException("Invalid login role.");
        }
        return role;
    }

    /** TS {@code ROLE_RANK}: an actor may create logins only for strictly lower ranks (OWNER exempt). */
    static void requireCanCreateLoginForRole(EmployeeActorContext ctx, String role) {
        int actorRank = loginRoleRank(ctx.actorRole());
        int targetRank = loginRoleRank(role);
        if (actorRank == Integer.MAX_VALUE) {
            return;
        }
        if (actorRank <= targetRank) {
            throw new BusinessException("You cannot create a login with a role equal to or above your own.");
        }
    }

    static int loginRoleRank(String role) {
        if (role == null) {
            return 0;
        }
        return switch (role) {
            case "OWNER" -> Integer.MAX_VALUE;
            case "HR_ADMIN" -> 6;
            case "PAYROLL_ADMIN" -> 5;
            case "HR_MANAGER" -> 4;
            case "DEPT_MANAGER" -> 3;
            case "TEAM_LEAD", "RECRUITER", "CUSTOM" -> 2;
            case "EMPLOYEE" -> 1;
            default -> 0;
        };
    }

    /** Builds the auth-owned login row; BCrypt(AuthServiceImpl signup parity): ACTIVE, no forced change. */
    static TenantUser newTenantUser(PasswordHasher passwordHasher, String tenantId, String email,
                                    String role, String rawPassword, String employeeId) {
        TenantUser user = new TenantUser();
        user.setTenantId(tenantId);
        user.setEmail(email);
        user.setPasswordHash(passwordHasher.hash(rawPassword));
        user.setRole(role);
        user.setStatus("ACTIVE");
        user.setMustChangePassword(Boolean.FALSE);
        user.setEmailVerified(Boolean.TRUE);
        user.setFailedLoginCount(0);
        user.setTotpEnabled(Boolean.FALSE);
        user.setEmployeeId(employeeId);
        LocalDateTime now = LocalDateTime.now();
        user.setCreatedAt(now);
        user.setUpdatedAt(now);
        return user;
    }
}
