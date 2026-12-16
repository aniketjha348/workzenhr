package com.workzenhr.modules.platformadmin.application;

/**
 * Platform-console user operations — interface only (no impl in this port wave).
 * Port of {@code platform-user.service.server.ts}. Implementations must keep
 * the TS guards: no self-disable/self-role-change, last-active-SUPER_ADMIN
 * protection (under a row lock), no temp password for disabled accounts,
 * session revocation on disable/reset, and PlatformAuditLog writes.
 */
public interface PlatformUserService {

    ListResponseDto<PlatformUserDto> listPlatformUsers();

    CreatePlatformUserResponseDto createPlatformUser(
            PlatformActorContextDto actor, CreatePlatformUserRequestDto body, String ip);

    PlatformUserResponseDto updatePlatformUser(
            PlatformActorContextDto actor, String id, UpdatePlatformUserRequestDto body, String ip);

    TempPasswordDto resetPlatformUserPassword(PlatformActorContextDto actor, String id, String ip);
}
