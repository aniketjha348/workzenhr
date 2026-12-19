package com.workzenhr.modules.communications.application;

import java.util.List;

/**
 * Caller identity for survey operations. Populated from the authenticated
 * tenant session by the controller - never from client headers.
 */
public record SurveyActorContext(
        String tenantId,
        String actorEmail,
        String actorRole,
        String actorUserId,
        List<String> permissions) {
}
