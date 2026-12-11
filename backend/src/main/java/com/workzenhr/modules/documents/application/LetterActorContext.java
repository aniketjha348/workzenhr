package com.workzenhr.modules.documents.application;

import java.util.List;

/**
 * Port of {@code LetterActorContext} (services/letter-dto.server.ts).
 * {@code tenantName} feeds the {@code {{companyName}}} letter placeholder.
 * Populated from request headers by the controller as a placeholder — see
 * docs/modules/documents.md Cross-module TODOs (auth tenant-context).
 */
public record LetterActorContext(
        String tenantId,
        String actorEmail,
        String actorRole,
        String tenantName,
        List<String> permissions,
        String employeeId) {

    public LetterActorContext {
        permissions = permissions == null ? List.of() : List.copyOf(permissions);
    }
}
