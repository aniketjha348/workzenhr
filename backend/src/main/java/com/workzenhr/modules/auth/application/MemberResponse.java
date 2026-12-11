package com.workzenhr.modules.auth.application;

/**
 * Member (tenant login account) row as returned by the roles listing and
 * member-role change — mirrors the TS member DTO ({@code memberDTO} /
 * {@code TenantUserDTO}). Date fields stay ISO-8601 strings (or
 * {@code null}) as in TS. {@code employeeId}/{@code employeeName} come from
 * the linked employee profile (employees module) and are {@code null} when
 * the login is not employee-linked.
 */
public record MemberResponse(
        String id,
        String email,
        String role,
        String customRoleId,
        String customRoleName,
        String status,
        String lastLoginAt,
        String employeeId,
        String employeeName,
        String createdAt
) {
}
