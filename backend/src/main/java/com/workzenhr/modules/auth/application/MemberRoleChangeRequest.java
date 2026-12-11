package com.workzenhr.modules.auth.application;

/**
 * Member-role change body — mirrors TS {@code MemberRoleChangeSchema}
 * ({@code validators/member.schema.ts}): exactly one of {@code role}
 * (OWNER | HR_ADMIN | HR_MANAGER | DEPT_MANAGER | TEAM_LEAD | PAYROLL_ADMIN |
 * RECRUITER | EMPLOYEE | CUSTOM) or {@code customRoleId} must be given, and
 * {@code OWNER} cannot be granted from here. Cross-field rules stay in the
 * service, as in TS.
 */
public record MemberRoleChangeRequest(
        String role,
        String customRoleId
) {
}
