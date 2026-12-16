package com.workzenhr.modules.communications.application;

/**
 * Mirrors TS {@code PollActorContext} (services/poll-dto.server.ts).
 * Populated from the authenticated tenant session by the controllers — never
 * from client-supplied headers.
 */
public record PollActorContext(
        String tenantId,
        String actorEmail,
        String actorRole,
        String actorUserId,
        String actorDepartmentId) {
}
