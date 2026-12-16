package com.workzenhr.modules.communications.application;

import java.util.List;

/**
 * Mirrors TS {@code HelpdeskActorContext} (services/helpdesk-dto.server.ts).
 * Populated from the authenticated tenant session by the controllers — never
 * from client-supplied headers.
 */
public record HelpdeskActorContext(
        String tenantId,
        String actorEmail,
        String actorRole,
        String actorUserId,
        String actorEmployeeId,
        List<String> permissions) {
}
