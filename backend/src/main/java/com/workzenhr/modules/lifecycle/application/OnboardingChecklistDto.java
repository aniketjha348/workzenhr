package com.workzenhr.modules.lifecycle.application;

import java.util.List;

/**
 * Return shape of {@code getOnboardingChecklist} in
 * {@code services/onboarding.service.server.ts}. There is no onboarding
 * table: items are computed from cross-module counts (organization,
 * employees, leave, payroll) plus tenant industry/about.
 */
public record OnboardingChecklistDto(
        List<OnboardingChecklistItemDto> items,
        Integer done,
        Integer total) {
}
