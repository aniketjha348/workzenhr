package com.workzenhr.modules.recruitment.application;

/**
 * Port of {@code InterviewActorContext} in {@code interview.service.server.ts}. {@code actorUserId}
 * is needed to exclude the scheduler from the "interview scheduled" permission-holder notification.
 */
public record InterviewActorContext(
        String tenantId, String actorEmail, String actorRole, String actorUserId) {}
