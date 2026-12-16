package com.workzenhr.modules.marketing.application;

/**
 * One graduated pricing tier in the public plans catalog.
 * Source: {@code billing/calculators/pricing-core.ts#PricingTier}
 * ({@code toSeats} null = open-ended top tier; amounts are integer paise).
 */
public record PublicPricingTierDto(
        Integer fromSeats,
        Integer toSeats,
        Integer perSeatMonthlyPaise) {
}
