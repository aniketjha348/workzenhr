package com.workzenhr.modules.communications.application;

import java.util.List;

/**
 * Mirrors TS {@code AnnouncementActorContext}
 * (services/announcement.service.server.ts). Populated from the authenticated
 * tenant session ({@code CurrentUserProvider}) by the controllers — never from
 * client-supplied headers.
 *
 * <p>{@code actorLocationId} / {@code actorDesignationId} are the extra org
 * dimensions used to evaluate a CUSTOM audience; the six-argument constructor
 * keeps older callers (and unit tests) source-compatible with them unset.
 */
public record AnnouncementActorContext(
        String tenantId,
        String actorEmail,
        String actorRole,
        String actorUserId,
        String actorDepartmentId,
        List<String> permissions,
        String actorLocationId,
        String actorDesignationId) {

    public AnnouncementActorContext(String tenantId, String actorEmail, String actorRole,
                                    String actorUserId, String actorDepartmentId,
                                    List<String> permissions) {
        this(tenantId, actorEmail, actorRole, actorUserId, actorDepartmentId, permissions, null, null);
    }
}
