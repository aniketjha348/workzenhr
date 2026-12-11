package com.workzenhr.modules.lifecycle.application;

/**
 * Port of the TS actor contexts ({@code ExitActorContext} and the identical
 * {@code TaskActorContext} / {@code TemplateActorContext} /
 * {@code ProbationActorContext} in {@code services/*-context|*.service.server.ts}).
 * The Java auth/tenant foundation does not exist yet, so controllers build
 * this from X-Tenant-Id / X-Actor-Email / X-Actor-Role headers (TODO: replace
 * with the tenant/auth resolver — see docs/modules/lifecycle.md).
 */
public record LifecycleActorContext(String tenantId, String actorEmail, String actorRole) {
}
