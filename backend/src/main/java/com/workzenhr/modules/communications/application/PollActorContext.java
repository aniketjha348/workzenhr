package com.workzenhr.modules.communications.application;

/**
 * Mirrors TS {@code PollActorContext} (services/poll-dto.server.ts).
 * Populated from the tenant/auth session by the future auth integration;
 * controllers currently build it from placeholder headers (see
 * docs/modules/communications.md TODOs).
 */
public record PollActorContext(
        String tenantId,
        String actorEmail,
        String actorRole,
        String actorUserId,
        String actorDepartmentId) {
}
