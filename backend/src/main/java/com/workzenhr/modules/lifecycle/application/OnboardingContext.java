package com.workzenhr.modules.lifecycle.application;

/**
 * Port of {@code OnboardingChecklistContext} in
 * {@code services/onboarding.service.server.ts}, plus {@code actorRole} so the
 * OWNER-only gate of GET /tenant/onboarding can be enforced by the future
 * service impl without the auth foundation. industry/about are tenant fields
 * supplied by the auth/tenant layer in TS; controllers currently read them
 * from headers (TODO: tenant resolver).
 */
public record OnboardingContext(String tenantId, String industry, String about, String actorRole) {
}
