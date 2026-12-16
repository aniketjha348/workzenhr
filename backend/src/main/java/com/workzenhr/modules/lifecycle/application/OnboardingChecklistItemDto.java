package com.workzenhr.modules.lifecycle.application;

/** One item of the OWNER setup checklist (GET /tenant/onboarding); see onboarding.service.server.ts. */
public record OnboardingChecklistItemDto(
        String key,
        String label,
        Boolean done,
        String hint) {
}
