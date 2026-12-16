package com.workzenhr.modules.billing.application;

import com.workzenhr.common.BusinessException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Pure pricing maths — faithful port of TS
 * {@code calculators/pricing-core.ts} (plus the throwing
 * {@code requireMonthlyPrice} variant from {@code services/pricing.server.ts}).
 * Stateless: no DB, no HTTP. All amounts are integer paise.
 *
 * <p>Port notes: TS {@code Number.isSafeInteger} (2^53-1) is mirrored with a
 * long bound; because {@link PriceOutcomeDTO} carries an {@code int}, amounts
 * above {@link Integer#MAX_VALUE} also fail closed as {@code INVALID_CONFIG}
 * instead of silently overflowing (the TS number could hold them, the Java
 * DTO cannot). {@code effectivePerSeatPaise} uses integer round-half-up,
 * identical to TS {@code Math.round} for the non-negative values involved.
 */
@Service
public class PricingServiceImpl implements PricingService {

    /** TS {@code Number.MAX_SAFE_INTEGER} bound for computed paise amounts. */
    private static final long MAX_SAFE_PAISE = 9_007_199_254_740_991L;

    @Override
    public int rupeesToPaise(double rupees) {
        if (!Double.isFinite(rupees) || rupees < 0) {
            throw new BusinessException("VALIDATION_FAILED", 400, "Amount must be a non-negative number.");
        }
        long paise = Math.round(rupees * 100);
        if (paise > Integer.MAX_VALUE) {
            throw new BusinessException("VALIDATION_FAILED", 400, "Amount is outside the supported range.");
        }
        return (int) paise;
    }

    @Override
    public double paiseToRupees(int paise) {
        if (paise < 0) {
            throw new BusinessException("VALIDATION_FAILED", 400, "Paise must be a non-negative integer.");
        }
        return paise / 100.0;
    }

    @Override
    public List<String> validatePlanPricing(PlanPricingDTO pricing) {
        List<String> errors = new ArrayList<>();
        if (pricing == null) {
            errors.add("Unknown pricing model.");
            return errors;
        }
        String model = pricing.pricingModel();
        if (!"FIXED_PER_SEAT".equals(model) && !"GRADUATED_TIERS".equals(model)) {
            errors.add("Unknown pricing model.");
        }
        if (pricing.perSeatMonthlyPaise() < 0) {
            errors.add("perSeatMonthlyPaise must be a non-negative integer (paise).");
        }
        if (pricing.perSeatYearlyPaise() < 0) {
            errors.add("perSeatYearlyPaise must be a non-negative integer (paise).");
        }
        if (pricing.includedSeats() < 0) {
            errors.add("includedSeats must be a non-negative integer.");
        }
        if (pricing.maxSeats() < 1) {
            errors.add("maxSeats must be at least 1.");
        }
        if (pricing.maxSeats() < pricing.includedSeats()) {
            errors.add("maxSeats cannot be below includedSeats.");
        }
        if ("CUSTOM".equals(pricing.annualPolicy()) && pricing.perSeatYearlyPaise() <= 0) {
            errors.add("The CUSTOM annual policy needs a yearly per-seat price.");
        }

        if ("GRADUATED_TIERS".equals(model)) {
            List<PricingTierDTO> tiers = pricing.tiers() == null ? List.of() : pricing.tiers();
            if (tiers.isEmpty()) {
                errors.add("GRADUATED_TIERS needs at least one tier.");
            }
            int expectedFrom = 1;
            for (int i = 0; i < tiers.size(); i++) {
                PricingTierDTO tier = tiers.get(i);
                if (tier.perSeatMonthlyPaise() < 0) {
                    errors.add("Tier " + (i + 1) + ": rate must be a non-negative integer.");
                }
                if (tier.fromSeats() != expectedFrom) {
                    errors.add("Tier " + (i + 1) + ": fromSeats must be " + expectedFrom + " (tiers are contiguous).");
                }
                if (tier.toSeats() == null) {
                    if (i != tiers.size() - 1) {
                        errors.add("Only the last tier may be open-ended.");
                    }
                } else if (tier.toSeats() < 0 || tier.toSeats() < tier.fromSeats()) {
                    errors.add("Tier " + (i + 1) + ": invalid toSeats.");
                } else {
                    expectedFrom = tier.toSeats() + 1;
                }
            }
            if (!tiers.isEmpty() && tiers.get(tiers.size() - 1).toSeats() != null) {
                errors.add("The last tier must be open-ended (toSeats: null).");
            }
        }
        return errors;
    }

    @Override
    public int billableSeats(int activeEmployees, int includedSeats) {
        if (activeEmployees < 0) {
            throw new BusinessException("VALIDATION_FAILED", 400, "activeEmployees must be a non-negative integer.");
        }
        if (includedSeats < 0) {
            throw new BusinessException("VALIDATION_FAILED", 400, "includedSeats must be a non-negative integer.");
        }
        return Math.max(0, activeEmployees - includedSeats);
    }

    @Override
    public PriceOutcomeDTO monthlyPrice(PlanPricingDTO pricing, int activeEmployees) {
        if (activeEmployees < 0) {
            return PriceOutcomeDTO.failure("INVALID_CONFIG", "activeEmployees must be a non-negative integer.");
        }
        List<String> errors = validatePlanPricing(pricing);
        if (!errors.isEmpty()) {
            return PriceOutcomeDTO.failure("INVALID_CONFIG", String.join(" ", errors));
        }
        if (activeEmployees > pricing.maxSeats()) {
            return PriceOutcomeDTO.failure(
                    "SEAT_LIMIT",
                    "This plan allows up to " + pricing.maxSeats() + " employees. Upgrade to add more.");
        }
        int billable = billableSeats(activeEmployees, pricing.includedSeats());
        long amountPaise = "GRADUATED_TIERS".equals(pricing.pricingModel())
                ? graduatedAmount(pricing.tiers() == null ? List.of() : pricing.tiers(), billable)
                : (long) billable * pricing.perSeatMonthlyPaise();
        if (!isSafeAmount(amountPaise)) {
            return PriceOutcomeDTO.failure("INVALID_CONFIG", "The computed amount is outside the safe range.");
        }
        int effectivePerSeat = activeEmployees > 0
                ? (int) roundHalfUp(amountPaise, activeEmployees)
                : 0;
        return PriceOutcomeDTO.success((int) amountPaise, billable, effectivePerSeat);
    }

    @Override
    public PriceOutcomeDTO yearlyPrice(PlanPricingDTO pricing, int activeEmployees) {
        PriceOutcomeDTO monthly = monthlyPrice(pricing, activeEmployees);
        if (!monthly.ok()) {
            return monthly;
        }
        long amountPaise;
        if ("TWELVE_MONTHS".equals(pricing.annualPolicy())) {
            amountPaise = (long) monthly.amountPaise() * 12;
        } else if ("TWO_MONTHS_FREE".equals(pricing.annualPolicy())) {
            amountPaise = (long) monthly.amountPaise() * 10;
        } else {
            // TS else-branch (CUSTOM and any unknown policy): billable x yearly rate.
            amountPaise = (long) monthly.billableSeats() * pricing.perSeatYearlyPaise();
        }
        if (!isSafeAmount(amountPaise)) {
            return PriceOutcomeDTO.failure("INVALID_CONFIG", "The computed amount is outside the safe range.");
        }
        return new PriceOutcomeDTO(
                true,
                (int) amountPaise,
                monthly.billableSeats(),
                monthly.effectivePerSeatPaise(),
                null,
                null);
    }

    @Override
    public int requireMonthlyPrice(PlanPricingDTO pricing, int activeEmployees) {
        PriceOutcomeDTO result = monthlyPrice(pricing, activeEmployees);
        if (result.ok()) {
            return result.amountPaise();
        }
        if ("SEAT_LIMIT".equals(result.code())) {
            throw new BusinessException("SEAT_LIMIT", 422, result.message());
        }
        throw new BusinessException("INVALID_PRICING_CONFIG", 422, result.message());
    }

    /** TS {@code graduatedAmount}: each seat range billed at its tier rate. */
    private static long graduatedAmount(List<PricingTierDTO> tiers, int billable) {
        long total = 0;
        for (PricingTierDTO tier : tiers) {
            if (billable < tier.fromSeats()) {
                break;
            }
            long upper = tier.toSeats() != null ? tier.toSeats() : billable;
            long seats = Math.max(0, Math.min((long) billable, upper) - tier.fromSeats() + 1);
            total += seats * tier.perSeatMonthlyPaise();
        }
        return total;
    }

    private static boolean isSafeAmount(long amountPaise) {
        return amountPaise >= 0 && amountPaise <= MAX_SAFE_PAISE && amountPaise <= Integer.MAX_VALUE;
    }

    /** Round-half-up of amount/active — TS {@code Math.round(amount / active)} for non-negative values. */
    private static long roundHalfUp(long amountPaise, int activeEmployees) {
        return (2 * amountPaise + activeEmployees) / (2L * activeEmployees);
    }
}
