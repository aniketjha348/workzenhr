package com.workzenhr.modules.platformadmin.application;

/**
 * Port of {@code PlatformActorContext} ({@code tenant-dto.server.ts}): the
 * authenticated platform operator supplied by the auth module's platform
 * context (TS {@code requirePlatformContext}). {@code actorRole} is null when
 * the caller does not know it; role gates themselves must be wired by auth /
 * Spring Security config — see docs/modules/platform-admin.md.
 */
public record PlatformActorContextDto(
        String actorId,
        String actorEmail,
        String actorRole) {
}
