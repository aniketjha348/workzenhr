package com.workzenhr.modules.marketing.application;

import java.util.List;

/**
 * One active plan row in the public plans catalog.
 * Source: {@code billing/services/plan.service.server.ts#listPublicPlans}
 * (canonical pricing fields plus the legacy rupee fields kept for older
 * consumers; note the public mapping omits {@code modulesInitialized}, unlike
 * the platform {@code planToDTO}). {@code features}/{@code tiers}/{@code modules}
 * are parsed from JSON text columns on the billing-owned Plan model.
 */
public record PublicPlanDto(
        String id,
        String key,
        String name,
        String description,
        Integer priceMonthly,
        Integer priceYearly,
        Integer maxEmployees,
        List<String> features,
        Boolean isActive,
        Boolean isPopular,
        Integer sortOrder,
        String pricingModel,
        Integer perSeatMonthlyPaise,
        Integer perSeatYearlyPaise,
        Integer includedSeats,
        Integer maxSeats,
        String annualPolicy,
        List<PublicPricingTierDto> tiers,
        List<String> modules,
        Integer version) {
}
