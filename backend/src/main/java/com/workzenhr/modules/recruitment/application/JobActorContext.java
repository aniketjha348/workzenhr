package com.workzenhr.modules.recruitment.application;

/** Port of {@code JobActorContext} in {@code job.service.server.ts} (tenant + actor for audits). */
public record JobActorContext(String tenantId, String actorEmail, String actorRole) {}
