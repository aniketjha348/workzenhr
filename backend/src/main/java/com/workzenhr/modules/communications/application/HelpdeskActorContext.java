package com.workzenhr.modules.communications.application;

import java.util.List;

/**
 * Mirrors TS {@code HelpdeskActorContext} (services/helpdesk-dto.server.ts).
 * Populated from the tenant/auth session by the future auth integration;
 * controllers currently build it from placeholder headers (see
 * docs/modules/communications.md TODOs).
 */
public record HelpdeskActorContext(
        String tenantId,
        String actorEmail,
        String actorRole,
        String actorUserId,
        String actorEmployeeId,
        List<String> permissions) {
}
