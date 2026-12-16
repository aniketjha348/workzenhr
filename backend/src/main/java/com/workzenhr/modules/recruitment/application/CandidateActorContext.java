package com.workzenhr.modules.recruitment.application;

/** Port of {@code CandidateActorContext} in {@code candidate.service.server.ts}. */
public record CandidateActorContext(String tenantId, String actorEmail, String actorRole) {}
