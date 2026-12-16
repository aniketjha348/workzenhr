package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Port of {@code payroll-engine-tax.ts}: progressive tax, surcharge, 87A rebate
 * and the PT slab lookup.
 *
 * <p><b>Rounding:</b> TS applies NO rounding in this file — {@code progressiveTax},
 * {@code applySurcharge} and {@code applyRebate} return unrounded JS numbers and
 * the caller (TDS) rounds once at the end. This port likewise returns exact
 * {@link BigDecimal} products/sums with no scaling. ({@code ptFor} returns a
 * configured slab amount verbatim.)</p>
 *
 * <p>TS object inputs are flattened to parameters; the mapping is documented per
 * method. Null numeric inputs are treated as 0 (TS NaN behaviour differs only
 * for non-finite inputs, which {@code BigDecimal} cannot represent).</p>
 */
public final class PayrollEngineTax {

    /** TS {@code applySurcharge} result {@code { surcharge, tax }}. */
    public record SurchargeResult(BigDecimal surcharge, BigDecimal tax) {
    }

    /** TS {@code applyRebate} result {@code { rebate, tax }}. */
    public record RebateResult(BigDecimal rebate, BigDecimal tax) {
    }

    private PayrollEngineTax() {
    }

    private static List<TaxSlab> sortedTaxSlabs(List<TaxSlab> slabs) {
        if (slabs == null || slabs.isEmpty()) {
            return List.of();
        }
        List<TaxSlab> copy = new ArrayList<>(slabs);
        copy.sort(Comparator.comparing(TaxSlab::upToAnnualIncome,
                Comparator.nullsLast(Comparator.<BigDecimal>naturalOrder())));
        return copy;
    }

    /** TS {@code progressiveTax(taxable, slabs)}: marginal-band tax, floored at 0, unrounded. */
    public static BigDecimal progressiveTax(BigDecimal taxable, List<TaxSlab> slabs) {
        BigDecimal tax = BigDecimal.ZERO;
        BigDecimal previousCap = BigDecimal.ZERO;
        BigDecimal t = PayrollEngineShared.orZero(taxable);
        for (TaxSlab slab : sortedTaxSlabs(slabs)) {
            if (t.compareTo(previousCap) <= 0) {
                break;
            }
            BigDecimal cap = PayrollEngineShared.orZero(slab.upToAnnualIncome());
            BigDecimal upper = t.min(cap);
            tax = tax.add(upper.subtract(previousCap).multiply(PayrollEngineShared.orZero(slab.rate())));
            previousCap = cap;
        }
        return PayrollEngineShared.maxZero(tax);
    }

    /**
     * TS {@code applySurcharge({ taxable, baseTax, slabs, surchargeSlabs, marginalRelief })}.
     * Quirk preserved: if taxable sits above every surcharge slab, the TS loop
     * never sets a rate and the surcharge is 0.
     */
    public static SurchargeResult applySurcharge(BigDecimal taxable, BigDecimal baseTax,
                                                 List<TaxSlab> slabs, List<TaxSlab> surchargeSlabs,
                                                 boolean marginalRelief) {
        BigDecimal t = PayrollEngineShared.orZero(taxable);
        BigDecimal base = PayrollEngineShared.orZero(baseTax);
        if (t.signum() <= 0 || surchargeSlabs == null || surchargeSlabs.isEmpty()) {
            return new SurchargeResult(BigDecimal.ZERO, base);
        }
        List<TaxSlab> sorted = sortedTaxSlabs(surchargeSlabs);
        BigDecimal rate = BigDecimal.ZERO;
        BigDecimal threshold = BigDecimal.ZERO;
        for (int i = 0; i < sorted.size(); i++) {
            TaxSlab s = sorted.get(i);
            BigDecimal cap = PayrollEngineShared.orZero(s.upToAnnualIncome());
            if (t.compareTo(cap) <= 0) {
                rate = PayrollEngineShared.orZero(s.rate());
                threshold = i == 0 ? BigDecimal.ZERO : PayrollEngineShared.orZero(sorted.get(i - 1).upToAnnualIncome());
                break;
            }
        }
        if (rate.signum() <= 0) {
            return new SurchargeResult(BigDecimal.ZERO, base);
        }
        BigDecimal surcharge = base.multiply(rate);
        if (marginalRelief) {
            BigDecimal capTax = progressiveTax(threshold, slabs).add(t.subtract(threshold));
            if (base.add(surcharge).compareTo(capTax) > 0) {
                surcharge = PayrollEngineShared.maxZero(capTax.subtract(base));
            }
        }
        return new SurchargeResult(surcharge, base.add(surcharge));
    }

    /**
     * TS {@code applyRebate({ taxable, tax, limitAnnual, maxRebate, marginalRelief, excludedIncome? })}:
     * Section 87A rebate. NEW regime in the shipped preset: nil tax up to the
     * limit, rebate capped, marginal relief above; OLD regime: no marginal relief.
     * {@code excludedIncome} (special-rate income) never counts toward the threshold.
     */
    public static RebateResult applyRebate(BigDecimal taxable, BigDecimal tax,
                                           BigDecimal limitAnnual, BigDecimal maxRebate,
                                           boolean marginalRelief, BigDecimal excludedIncome) {
        BigDecimal t = PayrollEngineShared.orZero(taxable);
        BigDecimal taxVal = PayrollEngineShared.orZero(tax);
        BigDecimal maxR = PayrollEngineShared.orZero(maxRebate);
        BigDecimal limit = PayrollEngineShared.orZero(limitAnnual);
        if (t.signum() <= 0 || taxVal.signum() <= 0 || maxR.signum() <= 0 || limit.signum() <= 0) {
            return new RebateResult(BigDecimal.ZERO, taxVal);
        }
        BigDecimal rebateIncome = PayrollEngineShared.maxZero(
                t.subtract(PayrollEngineShared.maxZero(PayrollEngineShared.orZero(excludedIncome))));
        if (rebateIncome.compareTo(limit) <= 0) {
            BigDecimal rebate = taxVal.min(maxR);
            return new RebateResult(rebate, taxVal.subtract(rebate));
        }
        if (!marginalRelief) {
            return new RebateResult(BigDecimal.ZERO, taxVal);
        }
        // Marginal relief: tax payable cannot exceed income above the limit.
        BigDecimal capped = PayrollEngineShared.maxZero(
                taxVal.min(rebateIncome.subtract(limit)));
        return new RebateResult(taxVal.subtract(capped), capped);
    }

    /** Overload without special-rate income (TS {@code excludedIncome} absent). */
    public static RebateResult applyRebate(BigDecimal taxable, BigDecimal tax,
                                           BigDecimal limitAnnual, BigDecimal maxRebate,
                                           boolean marginalRelief) {
        return applyRebate(taxable, tax, limitAnnual, maxRebate, marginalRelief, null);
    }

    /**
     * TS {@code ptFor(grossMonthly, slabs)}: first slab whose cap covers the
     * gross; above the top slab the top slab amount applies (never ₹0).
     */
    public static BigDecimal ptFor(BigDecimal grossMonthly, List<PtSlab> slabs) {
        BigDecimal gross = PayrollEngineShared.orZero(grossMonthly);
        if (gross.signum() <= 0 || slabs == null || slabs.isEmpty()) {
            return BigDecimal.ZERO;
        }
        List<PtSlab> sorted = new ArrayList<>(slabs);
        sorted.sort(Comparator.comparing(PtSlab::upToGrossMonthly,
                Comparator.nullsLast(Comparator.<BigDecimal>naturalOrder())));
        for (PtSlab slab : sorted) {
            if (slab.upToGrossMonthly() != null && gross.compareTo(slab.upToGrossMonthly()) <= 0) {
                return PayrollEngineShared.orZero(slab.amount());
            }
        }
        return PayrollEngineShared.orZero(sorted.get(sorted.size() - 1).amount());
    }
}
