package com.workzenhr.modules.lifecycle.application;

/**
 * Port of {@code services/onboarding.service.server.ts}. Interface only.
 * No onboarding table: the impl computes the OWNER setup checklist from
 * cross-module tenant counts (departments, employees, leave types, payroll
 * rules, office locations) — each needs its owning module's contract.
 */
public interface OnboardingService {

    /** GET /tenant/onboarding — OWNER-only setup checklist with done/total counts. */
    OnboardingChecklistDto getOnboardingChecklist(OnboardingContext ctx);
}
