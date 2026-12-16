package com.workzenhr.modules.billing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.workzenhr.modules.billing.domain.Plan;
import com.workzenhr.common.BusinessException;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Module catalog + subscription policy + plan-config bridge — ports of TS
 * {@code services/module-catalog.ts}, {@code calculators/subscription-policy.ts}
 * and {@code services/plan-config.server.ts} (cases derived directly from
 * those files' logic; no TS unit tests exist for them).
 */
class ModuleCatalogAndPolicyTest {

    private final ModuleCatalogServiceImpl catalog = new ModuleCatalogServiceImpl();
    private final SubscriptionPolicyServiceImpl policy = new SubscriptionPolicyServiceImpl();
    private final PlanConfigServiceImpl planConfig =
            new PlanConfigServiceImpl(new PricingServiceImpl(), catalog);

    @Test
    void catalogHas21ModulesWithExpectedFlagSplit() {
        assertThat(catalog.listModules()).hasSize(21);
        assertThat(catalog.legacyFeatureModules())
                .containsExactly("attendance", "leave", "payroll", "recruitment",
                        "performance", "documents", "reports");
        assertThat(catalog.alwaysOnModules()).hasSize(14);
        assertThat(catalog.getModule("payroll")).isPresent();
        assertThat(catalog.getModule("nope")).isEmpty();
    }

    @Test
    void legacyMappingByPlanKey() {
        assertThat(catalog.legacyFeatureModulesForPlan("starter"))
                .containsExactly("attendance", "leave");
        assertThat(catalog.legacyFeatureModulesForPlan("business"))
                .containsExactlyElementsOf(catalog.legacyFeatureModules());
        assertThat(catalog.legacyFeatureModulesForPlan(null))
                .containsExactlyElementsOf(catalog.legacyFeatureModules());
    }

    @Test
    void validateModuleKeysSplitsValidInvalidDuplicates() {
        ValidateModuleKeysResultDTO result = catalog.validateModuleKeys(
                List.of("leave", "nope", "leave", "payroll"));
        assertThat(result.valid()).containsExactly("leave", "payroll");
        assertThat(result.invalid()).containsExactly("nope");
        assertThat(result.duplicates()).containsExactly("leave");
    }

    @Test
    void parsePlanModulesNullMalformedAndEmpty() {
        assertThat(catalog.parsePlanModules(null).initialized()).isFalse();
        assertThat(catalog.parsePlanModules("not-json").initialized()).isFalse();
        assertThat(catalog.parsePlanModules("[1,2]").initialized()).isFalse();

        ParsePlanModulesResultDTO empty = catalog.parsePlanModules("[]");
        assertThat(empty.initialized()).isTrue();
        assertThat(empty.modules()).isEmpty();

        ParsePlanModulesResultDTO parsed = catalog.parsePlanModules("[\"leave\",\"bogus\"]");
        assertThat(parsed.initialized()).isTrue();
        assertThat(parsed.modules()).containsExactly("leave");
        assertThat(parsed.invalid()).containsExactly("bogus");
    }

    @Test
    void gatedModuleFromPathOnlyFlagsLegacyModules() {
        assertThat(catalog.gatedModuleFromPath("/tenant/payroll/runs"))
                .contains("payroll");
        assertThat(catalog.gatedModuleFromPath("/tenant/employees")).isEmpty();
        assertThat(catalog.gatedModuleFromPath("/platform/plans")).isEmpty();
        assertThat(catalog.gatedModuleFromPath(null)).isEmpty();
    }

    @Test
    void resolveEntitledModulesGrandfatheringOrder() {
        // Snapshot initialized wins, always-on unioned first.
        List<String> fromSnapshot = catalog.resolveEntitledModules(
                "[\"payroll\"]", "[\"leave\"]", "starter");
        assertThat(fromSnapshot).contains("payroll").doesNotContain("leave");
        assertThat(fromSnapshot.get(0)).isEqualTo("dashboard");

        // Malformed snapshot falls back a level to the plan.
        List<String> fromPlan = catalog.resolveEntitledModules(
                "garbage", "[\"leave\"]", "starter");
        assertThat(fromPlan).contains("leave").doesNotContain("payroll");

        // Both uninitialized -> legacy per-plan mapping.
        List<String> legacy = catalog.resolveEntitledModules(null, null, "starter");
        assertThat(legacy).contains("attendance", "leave").doesNotContain("payroll");
    }

    @Test
    void subscriptionAccessGraceWindowAndStates() {
        Instant end = Instant.parse("2026-06-15T04:00:00Z");

        // Inside grace (period end + 3 days): still valid.
        assertThat(policy.subscriptionAccess(new SubscriptionAccessInputDTO(
                "ACTIVE", end, null, end.plusSeconds(3 * 86_400L))).valid()).isTrue();

        // Past grace (period end + 8 days): PERIOD_ENDED.
        SubscriptionAccessDTO expired = policy.subscriptionAccess(new SubscriptionAccessInputDTO(
                "ACTIVE", end, null, end.plusSeconds(8 * 86_400L)));
        assertThat(expired.valid()).isFalse();
        assertThat(expired.reason()).isEqualTo("PERIOD_ENDED");
        assertThat(expired.endedAt()).isEqualTo(end);

        // Cancelled wins immediately, endedAt prefers cancelledAt.
        Instant cancelledAt = end.minusSeconds(86_400);
        SubscriptionAccessDTO cancelled = policy.subscriptionAccess(new SubscriptionAccessInputDTO(
                "CANCELLED", end, cancelledAt, end));
        assertThat(cancelled.reason()).isEqualTo("CANCELLED");
        assertThat(cancelled.endedAt()).isEqualTo(cancelledAt);

        SubscriptionAccessDTO expiredStatus = policy.subscriptionAccess(new SubscriptionAccessInputDTO(
                "EXPIRED", end, null, end));
        assertThat(expiredStatus.reason()).isEqualTo("EXPIRED");

        // No period data fails open (TS rule).
        assertThat(policy.subscriptionAccess(new SubscriptionAccessInputDTO(
                "ACTIVE", null, null, end)).valid()).isTrue();
    }

    @Test
    void effectiveSeatLimitMirrorsTsTruthiness() {
        // Purchased seats win when no snapshot cap exists.
        assertThat(policy.effectiveSeatLimit(
                new EffectiveSeatLimitInputDTO(25, 500, null))).isEqualTo(25);
        // Snapshot cap bounds purchased seats.
        assertThat(policy.effectiveSeatLimit(
                new EffectiveSeatLimitInputDTO(600, 500, 500))).isEqualTo(500);
        // Snapshot cap of 0 is falsy in TS -> purchased seats unbounded.
        assertThat(policy.effectiveSeatLimit(
                new EffectiveSeatLimitInputDTO(600, 500, 0))).isEqualTo(600);
        // No purchased seats -> plan/snapshot cap, null when unknown.
        assertThat(policy.effectiveSeatLimit(
                new EffectiveSeatLimitInputDTO(0, 500, null))).isEqualTo(500);
        assertThat(policy.effectiveSeatLimit(
                new EffectiveSeatLimitInputDTO(null, null, null))).isNull();
    }

    @Test
    void mergePlanConfigLegacyFallbackAndFractionalGuard() {
        // Legacy rupee fields convert to paise while canonical fields omitted.
        PlanConfigDTO merged = planConfig.mergePlanConfig(null, new PlanConfigOverridesDTO(
                null, null, null, null, null, null, null, 149, 1490, 250));
        assertThat(merged.perSeatMonthlyPaise()).isEqualTo(14_900);
        assertThat(merged.perSeatYearlyPaise()).isEqualTo(149_000);
        assertThat(merged.maxSeats()).isEqualTo(250);
        assertThat(planConfig.legacyPlanFields(merged).priceMonthly()).isEqualTo(149);

        // Fractional paise cannot be represented in legacy rupee columns.
        assertThatThrownBy(() -> planConfig.mergePlanConfig(null, new PlanConfigOverridesDTO(
                null, 14_950, null, null, null, null, null, null, null, null)))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode())
                        .isEqualTo("FRACTIONAL_LEGACY_PRICE"));

        // Invalid config (maxSeats < includedSeats) -> INVALID_PLAN_CONFIG.
        assertThatThrownBy(() -> planConfig.mergePlanConfig(null, new PlanConfigOverridesDTO(
                null, null, null, 20, 10, null, null, null, null, null)))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode())
                        .isEqualTo("INVALID_PLAN_CONFIG"));
    }

    @Test
    void effectiveModulesRejectsUnknownKeysAndPreservesNull() {
        assertThat(planConfig.effectiveModules(null)).isEmpty();
        String effective = planConfig.effectiveModules(List.of("leave")).orElseThrow();
        assertThat(effective).startsWith("[\"dashboard\"").contains("\"leave\"");
        assertThatThrownBy(() -> planConfig.effectiveModules(List.of("bogus")))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode())
                        .isEqualTo("INVALID_MODULES"));
    }

    @Test
    void snapshotFromPlanUsesLegacyMappingWhenModulesUninitialized() {
        Plan plan = new Plan();
        plan.setKey("starter");
        plan.setVersion(4);
        plan.setModules(null);
        plan.setPricingModel("FIXED_PER_SEAT");
        plan.setPerSeatMonthlyPaise(0);
        plan.setPerSeatYearlyPaise(0);
        plan.setIncludedSeats(10);
        plan.setMaxSeats(10);
        plan.setAnnualPolicy("TWELVE_MONTHS");
        plan.setTiersJson("[]");

        SubscriptionSnapshotValuesDTO snapshot = planConfig.snapshotFromPlan(plan);

        assertThat(snapshot.planVersion()).isEqualTo(4);
        assertThat(snapshot.modules()).contains("\"attendance\"").contains("\"leave\"")
                .doesNotContain("\"payroll\"");
    }
}
