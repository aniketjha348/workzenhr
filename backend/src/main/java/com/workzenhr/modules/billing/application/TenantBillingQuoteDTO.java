package com.workzenhr.modules.billing.application;

/**
 * Server-computed price preview for a plan/seat/cycle selection.
 *
 * @param listAmountPaise full price of the target selection for one cycle
 * @param creditPaise     unused value of the current cycle (ACTIVE paid only)
 * @param duePaise        amount to charge now ({@code max(0, list - credit)})
 * @param downgrade       target costs less than today: scheduled, not charged
 * @param blockedReason   why this selection cannot be bought, or null
 */
public record TenantBillingQuoteDTO(
        String planKey,
        String planName,
        String billingCycle,
        int seats,
        long listAmountPaise,
        long creditPaise,
        long duePaise,
        String currency,
        boolean downgrade,
        String blockedReason) {
}
