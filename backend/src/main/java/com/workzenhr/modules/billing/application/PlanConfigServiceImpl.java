package com.workzenhr.modules.billing.application;

import com.workzenhr.modules.billing.domain.Plan;
import com.workzenhr.common.BusinessException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Plan configuration bridge — port of TS
 * {@code services/plan-config.server.ts}. Bridges canonical paise fields
 * with the legacy rupee columns and validates through
 * {@link PricingServiceImpl} / {@link ModuleCatalogServiceImpl} semantics.
 * Billing-internal only: no DB writes here (callers persist).
 *
 * <p>Error mapping: TS {@code ApiError(422, INVALID_PLAN_CONFIG /
 * FRACTIONAL_LEGACY_PRICE / INVALID_MODULES)} becomes
 * {@link BusinessException} with the same code and status 422.
 */
@Service
public class PlanConfigServiceImpl implements PlanConfigService {

    /** TS {@code DEFAULT_CONFIG} in plan-config.server.ts. */
    private static final PlanConfigDTO DEFAULT_CONFIG = new PlanConfigDTO(
            "FIXED_PER_SEAT", 0, 0, 0, 10, "TWELVE_MONTHS", List.of());

    private final PricingService pricingService;
    private final ModuleCatalogService moduleCatalogService;

    public PlanConfigServiceImpl(PricingService pricingService, ModuleCatalogService moduleCatalogService) {
        this.pricingService = pricingService;
        this.moduleCatalogService = moduleCatalogService;
    }

    @Override
    public PlanConfigDTO mergePlanConfig(PlanConfigDTO current, PlanConfigOverridesDTO overrides) {
        PlanConfigDTO base = current != null ? current : DEFAULT_CONFIG;
        PlanConfigOverridesDTO safeOverrides = overrides != null
                ? overrides
                : new PlanConfigOverridesDTO(null, null, null, null, null, null, null, null, null, null);

        int perSeatMonthlyPaise = safeOverrides.perSeatMonthlyPaise() != null
                ? safeOverrides.perSeatMonthlyPaise()
                : safeOverrides.priceMonthly() != null
                ? legacyRupeesToPaise(safeOverrides.priceMonthly())
                : base.perSeatMonthlyPaise();
        int perSeatYearlyPaise = safeOverrides.perSeatYearlyPaise() != null
                ? safeOverrides.perSeatYearlyPaise()
                : safeOverrides.priceYearly() != null
                ? legacyRupeesToPaise(safeOverrides.priceYearly())
                : base.perSeatYearlyPaise();

        PlanConfigDTO merged = new PlanConfigDTO(
                safeOverrides.pricingModel() != null ? safeOverrides.pricingModel() : base.pricingModel(),
                perSeatMonthlyPaise,
                perSeatYearlyPaise,
                safeOverrides.includedSeats() != null ? safeOverrides.includedSeats() : base.includedSeats(),
                safeOverrides.maxSeats() != null
                        ? safeOverrides.maxSeats()
                        : safeOverrides.maxEmployees() != null ? safeOverrides.maxEmployees() : base.maxSeats(),
                safeOverrides.annualPolicy() != null ? safeOverrides.annualPolicy() : base.annualPolicy(),
                safeOverrides.tiers() != null ? safeOverrides.tiers() : nullSafeTiers(base.tiers()));

        List<String> errors = pricingService.validatePlanPricing(toPlanPricing(merged));
        if (!errors.isEmpty()) {
            throw new BusinessException(
                    "INVALID_PLAN_CONFIG", 422, String.join(" ", errors));
        }
        // Legacy columns are still consumed elsewhere: refuse values the
        // integer rupee fields cannot represent exactly (TS guard).
        if (merged.perSeatMonthlyPaise() % 100 != 0 || merged.perSeatYearlyPaise() % 100 != 0) {
            throw new BusinessException(
                    "FRACTIONAL_LEGACY_PRICE",
                    422,
                    "Prices must be whole rupees until the legacy rupee consumers are removed.");
        }
        return merged;
    }

    @Override
    public boolean planPricingEqual(PlanConfigDTO a, PlanConfigDTO b) {
        if (a == b) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        if (!Objects.equals(a.pricingModel(), b.pricingModel())
                || a.perSeatMonthlyPaise() != b.perSeatMonthlyPaise()
                || a.perSeatYearlyPaise() != b.perSeatYearlyPaise()
                || a.includedSeats() != b.includedSeats()
                || a.maxSeats() != b.maxSeats()
                || !Objects.equals(a.annualPolicy(), b.annualPolicy())) {
            return false;
        }
        List<PricingTierDTO> tiersA = nullSafeTiers(a.tiers());
        List<PricingTierDTO> tiersB = nullSafeTiers(b.tiers());
        if (tiersA.size() != tiersB.size()) {
            return false;
        }
        for (int i = 0; i < tiersA.size(); i++) {
            PricingTierDTO tierA = tiersA.get(i);
            PricingTierDTO tierB = tiersB.get(i);
            if (tierA.fromSeats() != tierB.fromSeats()
                    || !Objects.equals(tierA.toSeats(), tierB.toSeats())
                    || tierA.perSeatMonthlyPaise() != tierB.perSeatMonthlyPaise()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public LegacyPlanFieldsDTO legacyPlanFields(PlanConfigDTO config) {
        // TS divides by 100 (float); merged configs are whole-rupee guarded,
        // so integer division matches. Direct fractional input truncates —
        // the DTO's int fields cannot represent fractional rupees.
        return new LegacyPlanFieldsDTO(
                config.perSeatMonthlyPaise() / 100,
                config.perSeatYearlyPaise() / 100,
                config.maxSeats());
    }

    @Override
    public PlanConfigDTO planConfigOf(Plan plan) {
        if (plan == null) {
            return DEFAULT_CONFIG;
        }
        List<PricingTierDTO> tiers = BillingJson.parseTiersSafe(plan.getTiersJson());
        return new PlanConfigDTO(
                "GRADUATED_TIERS".equals(plan.getPricingModel()) ? "GRADUATED_TIERS" : "FIXED_PER_SEAT",
                plan.getPerSeatMonthlyPaise(),
                plan.getPerSeatYearlyPaise(),
                plan.getIncludedSeats(),
                plan.getMaxSeats(),
                isTwoMonthsFreeOrCustom(plan.getAnnualPolicy()) ? plan.getAnnualPolicy() : "TWELVE_MONTHS",
                tiers);
    }

    @Override
    public Optional<String> effectiveModules(List<String> input) {
        if (input == null) {
            return Optional.empty();
        }
        ValidateModuleKeysResultDTO validated = moduleCatalogService.validateModuleKeys(input);
        if (!validated.invalid().isEmpty() || !validated.duplicates().isEmpty()) {
            throw new BusinessException(
                    "INVALID_MODULES", 422, "Some module keys are unknown or duplicated.");
        }
        LinkedHashSet<String> union = new LinkedHashSet<>(moduleCatalogService.alwaysOnModules());
        union.addAll(validated.valid());
        return Optional.of(BillingJson.stringArrayToJson(new ArrayList<>(union)));
    }

    @Override
    public SubscriptionSnapshotValuesDTO snapshotFromPlan(Plan plan) {
        PlanConfigDTO config = planConfigOf(plan);
        ParsePlanModulesResultDTO parsed = moduleCatalogService.parsePlanModules(plan.getModules());
        List<String> modules = parsed.initialized()
                ? parsed.modules()
                : moduleCatalogService.modulesForPlanKey(plan.getKey());
        return new SubscriptionSnapshotValuesDTO(
                plan.getVersion(),
                config.pricingModel(),
                config.perSeatMonthlyPaise(),
                config.perSeatYearlyPaise(),
                config.includedSeats(),
                config.maxSeats(),
                config.annualPolicy(),
                BillingJson.tiersToJson(config.tiers()),
                BillingJson.stringArrayToJson(modules));
    }

    private static boolean isTwoMonthsFreeOrCustom(String annualPolicy) {
        return "TWO_MONTHS_FREE".equals(annualPolicy) || "CUSTOM".equals(annualPolicy);
    }

    private static List<PricingTierDTO> nullSafeTiers(List<PricingTierDTO> tiers) {
        return tiers != null ? tiers : List.of();
    }

    private static PlanPricingDTO toPlanPricing(PlanConfigDTO config) {
        return new PlanPricingDTO(
                config.pricingModel(),
                config.perSeatMonthlyPaise(),
                config.perSeatYearlyPaise(),
                config.includedSeats(),
                config.maxSeats(),
                config.annualPolicy(),
                nullSafeTiers(config.tiers()));
    }

    /** Legacy rupee override -&gt; paise (TS: {@code priceMonthly * 100}), range-guarded. */
    private static int legacyRupeesToPaise(int rupees) {
        long paise = (long) rupees * 100L;
        if (paise < 0 || paise > Integer.MAX_VALUE) {
            throw new BusinessException(
                    "INVALID_PLAN_CONFIG", 422, "Legacy rupee price is outside the supported range.");
        }
        return (int) paise;
    }
}
