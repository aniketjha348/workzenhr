package com.workzenhr.modules.communications.application;

/**
 * Mirrors TS {@code PollActorContext} (services/poll-dto.server.ts).
 * Populated from the authenticated tenant session by the controllers — never
 * from client-supplied headers.
 *
 * <p>{@code actorLocationId} / {@code actorDesignationId} are the extra org
 * dimensions used to evaluate a CUSTOM audience; the five-argument
 * constructor keeps older callers source-compatible with them unset.
 */
public record PollActorContext(
        String tenantId,
        String actorEmail,
        String actorRole,
        String actorUserId,
        String actorDepartmentId,
        String actorLocationId,
        String actorDesignationId) {

    public PollActorContext(String tenantId, String actorEmail, String actorRole,
                            String actorUserId, String actorDepartmentId) {
        this(tenantId, actorEmail, actorRole, actorUserId, actorDepartmentId, null, null);
    }
}
