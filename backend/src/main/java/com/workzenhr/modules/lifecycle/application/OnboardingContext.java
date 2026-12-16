package com.workzenhr.modules.lifecycle.application;

/**
 * Port of {@code OnboardingChecklistContext} in
 * {@code services/onboarding.service.server.ts}, plus {@code actorRole} so the
 * OWNER-only gate of GET /tenant/onboarding can be enforced by the future
 * service impl. {@code industry}/{@code about} are read from the tenant profile
 * port by the controller (null when the profile has no value).
 */
public record OnboardingContext(String tenantId, String industry, String about, String actorRole) {
}
