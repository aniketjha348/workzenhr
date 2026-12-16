package com.workzenhr.modules.lifecycle.application;

/**
 * Port of the TS actor contexts ({@code ExitActorContext} and the identical
 * {@code TaskActorContext} / {@code TemplateActorContext} /
 * {@code ProbationActorContext} in {@code services/*-context|*.service.server.ts}).
 * Controllers build this from the authenticated session
 * ({@code CurrentUserProvider}) — tenant id, email and role are server-derived,
 * never read from client headers.
 */
public record LifecycleActorContext(String tenantId, String actorEmail, String actorRole) {
}
