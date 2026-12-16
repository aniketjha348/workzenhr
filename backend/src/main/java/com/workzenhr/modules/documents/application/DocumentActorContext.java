package com.workzenhr.modules.documents.application;

import java.util.List;

/**
 * Port of {@code DocumentActorContext} (services/document-dto.server.ts).
 * Populated by the controller from the authenticated tenant session
 * ({@link com.workzenhr.modules.auth.application.CurrentUserProvider}); no
 * identity field is ever read from request headers or the body.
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
