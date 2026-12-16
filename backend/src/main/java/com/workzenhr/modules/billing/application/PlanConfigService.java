package com.workzenhr.modules.billing.application;

import com.workzenhr.modules.billing.domain.Plan;

import java.util.Optional;

/**
 * Plan configuration bridge — port of
 * {@code services/plan-config.server.ts} ({@code mergePlanConfig},
 * {@code planPricingEqual}, {@code legacyPlanFields}, {@code planConfigOf},
 * {@code effectiveModules}, {@code snapshotFromPlan}). Bridges canonical
 * paise fields with the legacy rupee columns and validates through
 * {@link PricingService} / {@link ModuleCatalogService} semantics.
 * Throws {@link com.workzenhr.common.BusinessException} on invalid config
 * (TS: 422 INVALID_PLAN_CONFIG / FRACTIONAL_LEGACY_PRICE / INVALID_MODULES).
 */
public interface PlanConfigService {

    /** Merge overrides onto {@code current} (null = defaults), then validate. */
    PlanConfigDTO mergePlanConfig(PlanConfigDTO current, PlanConfigOverridesDTO overrides);

    /** Structural equality — plan version bumps only on a real change. */
    boolean planPricingEqual(PlanConfigDTO a, PlanConfigDTO b);

    LegacyPlanFieldsDTO legacyPlanFields(PlanConfigDTO config);

    /** Read the canonical config of an existing Plan row (tiers from JSON). */
    PlanConfigDTO planConfigOf(Plan plan);

    /**
     * Effective modules JSON to persist: empty when {@code input} is null
     * (preserve stored value incl. NULL); otherwise always-on + selected.
     */
    Optional<String> effectiveModules(java.util.List<String> input);

    /** Freeze a plan's effective terms into snapshot values. */
    SubscriptionSnapshotValuesDTO snapshotFromPlan(Plan plan);
}
