package com.workzenhr.modules.documents.application;

import java.util.List;

/**
 * Port of {@code DocumentActorContext} (services/document-dto.server.ts).
 * In TS this comes from the auth module's tenant-context; in this port the
 * controller currently populates it from request headers as a placeholder —
 * see docs/modules/documents.md Cross-module TODOs.
 */
public record DocumentActorContext(
        String tenantId,
        String actorEmail,
        String actorRole,
        String userId,
        List<String> permissions,
        String employeeId) {

    public DocumentActorContext {
        permissions = permissions == null ? List.of() : List.copyOf(permissions);
    }
}
