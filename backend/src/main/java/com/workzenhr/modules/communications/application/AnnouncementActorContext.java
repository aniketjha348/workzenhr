package com.workzenhr.modules.communications.application;

import java.util.List;

/**
 * Mirrors TS {@code AnnouncementActorContext}
 * (services/announcement.service.server.ts). Populated from the tenant/auth
 * session by the future auth integration; controllers currently build it
 * from placeholder headers (see docs/modules/communications.md TODOs).
 */
public record AnnouncementActorContext(
        String tenantId,
        String actorEmail,
        String actorRole,
        String actorUserId,
        String actorDepartmentId,
        List<String> permissions) {
}
