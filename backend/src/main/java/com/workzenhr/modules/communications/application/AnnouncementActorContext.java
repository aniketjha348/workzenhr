package com.workzenhr.modules.communications.application;

import java.util.List;

/**
 * Mirrors TS {@code AnnouncementActorContext}
 * (services/announcement.service.server.ts). Populated from the authenticated
 * tenant session ({@code CurrentUserProvider}) by the controllers — never from
 * client-supplied headers.
 */
public record AnnouncementActorContext(
        String tenantId,
        String actorEmail,
        String actorRole,
        String actorUserId,
        String actorDepartmentId,
        List<String> permissions) {
}
