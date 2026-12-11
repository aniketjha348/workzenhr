package com.workzenhr.modules.auth.application;

/**
 * Member-role change result — mirrors the TS {@code { member }} body
 * returned by {@code PATCH /tenant/members/{userId}/role}.
 */
public record MemberRoleChangeResponse(
        MemberResponse member
) {
}
