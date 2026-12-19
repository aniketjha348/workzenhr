package com.workzenhr.modules.communications.application;

import java.util.List;

/** Authenticated tenant actor for the engagement feed (issue #117). */
public record FeedActorContext(
        String tenantId,
        String actorEmail,
        String actorRole,
        String actorUserId,
        String actorEmployeeId,
        String actorDepartmentId,
        String actorLocationId,
        String actorDesignationId,
        List<String> permissions) {
}
