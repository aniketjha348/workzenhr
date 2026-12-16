package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.util.List;

/**
 * Port of the {@code tds} section of {@code PayrollRuleConfig} in {@code types.ts}.
 * All fields are nullable (TS optional fields / partial legacy configs);
 * {@code normalizeRuleConfig} back-fills them. Lists are defensively copied
 * when present. {@code chapterVIACaps} is a (possibly partial) tenant override;
 * the calculator merges it over the shipped caps.
 */
public record TdsConfig(
        Boolean enabled,
        BigDecimal standardDeductionAnnual,
        List<TaxSlab> slabs,
        BigDecimal cessRate,
        BigDecimal rebateLimitAnnual,
        BigDecimal rebateMaxAmount,
        Boolean rebateMarginalRelief,
        BigDecimal oldRebateLimitAnnual,
        BigDecimal oldRebateMaxAmount,
        BigDecimal oldStandardDeductionAnnual,
        List<TaxSlab> oldSlabs,
        List<TaxSlab> surchargeSlabs,
        List<TaxSlab> oldSurchargeSlabs,
        Boolean marginalRelief,
        BigDecimal seniorBasicExemptionAnnual,
        BigDecimal verySeniorBasicExemptionAnnual,
        ChapterVIACaps chapterVIACaps) {

    public TdsConfig {
        slabs = slabs == null ? null : List.copyOf(slabs);
        oldSlabs = oldSlabs == null ? null : List.copyOf(oldSlabs);
        surchargeSlabs = surchargeSlabs == null ? null : List.copyOf(surchargeSlabs);
        oldSurchargeSlabs = oldSurchargeSlabs == null ? null : List.copyOf(oldSurchargeSlabs);
    }

    public boolean isEnabled() {
        return Boolean.TRUE.equals(enabled);
    }

    /** Field-by-field spread overlay: this config wins where non-null, else {@code base}. */
    public TdsConfig overlayOn(TdsConfig base) {
        if (base == null) {
            return this;
        }
        return new TdsConfig(
                enabled != null ? enabled : base.enabled,
                standardDeductionAnnual != null ? standardDeductionAnnual : base.standardDeductionAnnual,
                slabs != null ? slabs : base.slabs,
                cessRate != null ? cessRate : base.cessRate,
                rebateLimitAnnual != null ? rebateLimitAnnual : base.rebateLimitAnnual,
                rebateMaxAmount != null ? rebateMaxAmount : base.rebateMaxAmount,
                rebateMarginalRelief != null ? rebateMarginalRelief : base.rebateMarginalRelief,
                oldRebateLimitAnnual != null ? oldRebateLimitAnnual : base.oldRebateLimitAnnual,
                oldRebateMaxAmount != null ? oldRebateMaxAmount : base.oldRebateMaxAmount,
                oldStandardDeductionAnnual != null ? oldStandardDeductionAnnual : base.oldStandardDeductionAnnual,
                oldSlabs != null ? oldSlabs : base.oldSlabs,
                surchargeSlabs != null ? surchargeSlabs : base.surchargeSlabs,
                oldSurchargeSlabs != null ? oldSurchargeSlabs : base.oldSurchargeSlabs,
                marginalRelief != null ? marginalRelief : base.marginalRelief,
                seniorBasicExemptionAnnual != null ? seniorBasicExemptionAnnual : base.seniorBasicExemptionAnnual,
                verySeniorBasicExemptionAnnual != null ? verySeniorBasicExemptionAnnual : base.verySeniorBasicExemptionAnnual,
                chapterVIACaps != null ? chapterVIACaps : base.chapterVIACaps);
    }

    public TdsConfig withEnabled(Boolean v) {
        return new TdsConfig(v, standardDeductionAnnual, slabs, cessRate, rebateLimitAnnual, rebateMaxAmount,
                rebateMarginalRelief, oldRebateLimitAnnual, oldRebateMaxAmount, oldStandardDeductionAnnual, oldSlabs,
                surchargeSlabs, oldSurchargeSlabs, marginalRelief, seniorBasicExemptionAnnual,
                verySeniorBasicExemptionAnnual, chapterVIACaps);
    }

    public TdsConfig withSlabs(List<TaxSlab> v) {
        return new TdsConfig(enabled, standardDeductionAnnual, v, cessRate, rebateLimitAnnual, rebateMaxAmount,
                rebateMarginalRelief, oldRebateLimitAnnual, oldRebateMaxAmount, oldStandardDeductionAnnual, oldSlabs,
                surchargeSlabs, oldSurchargeSlabs, marginalRelief, seniorBasicExemptionAnnual,
                verySeniorBasicExemptionAnnual, chapterVIACaps);
    }

    public TdsConfig withOldSlabs(List<TaxSlab> v) {
        return new TdsConfig(enabled, standardDeductionAnnual, slabs, cessRate, rebateLimitAnnual, rebateMaxAmount,
                rebateMarginalRelief, oldRebateLimitAnnual, oldRebateMaxAmount, oldStandardDeductionAnnual, v,
                surchargeSlabs, oldSurchargeSlabs, marginalRelief, seniorBasicExemptionAnnual,
                verySeniorBasicExemptionAnnual, chapterVIACaps);
    }

    public TdsConfig withRebateLimitAnnual(BigDecimal v) {
        return new TdsConfig(enabled, standardDeductionAnnual, slabs, cessRate, v, rebateMaxAmount,
                rebateMarginalRelief, oldRebateLimitAnnual, oldRebateMaxAmount, oldStandardDeductionAnnual, oldSlabs,
                surchargeSlabs, oldSurchargeSlabs, marginalRelief, seniorBasicExemptionAnnual,
                verySeniorBasicExemptionAnnual, chapterVIACaps);
    }

    public TdsConfig withRebateMaxAmount(BigDecimal v) {
        return new TdsConfig(enabled, standardDeductionAnnual, slabs, cessRate, rebateLimitAnnual, v,
                rebateMarginalRelief, oldRebateLimitAnnual, oldRebateMaxAmount, oldStandardDeductionAnnual, oldSlabs,
                surchargeSlabs, oldSurchargeSlabs, marginalRelief, seniorBasicExemptionAnnual,
                verySeniorBasicExemptionAnnual, chapterVIACaps);
    }

    public TdsConfig withOldRebateLimitAnnual(BigDecimal v) {
        return new TdsConfig(enabled, standardDeductionAnnual, slabs, cessRate, rebateLimitAnnual, rebateMaxAmount,
                rebateMarginalRelief, v, oldRebateMaxAmount, oldStandardDeductionAnnual, oldSlabs,
                surchargeSlabs, oldSurchargeSlabs, marginalRelief, seniorBasicExemptionAnnual,
                verySeniorBasicExemptionAnnual, chapterVIACaps);
    }

    public TdsConfig withOldRebateMaxAmount(BigDecimal v) {
        return new TdsConfig(enabled, standardDeductionAnnual, slabs, cessRate, rebateLimitAnnual, rebateMaxAmount,
                rebateMarginalRelief, oldRebateLimitAnnual, v, oldStandardDeductionAnnual, oldSlabs,
                surchargeSlabs, oldSurchargeSlabs, marginalRelief, seniorBasicExemptionAnnual,
                verySeniorBasicExemptionAnnual, chapterVIACaps);
    }

    public TdsConfig withChapterVIACaps(ChapterVIACaps v) {
        return new TdsConfig(enabled, standardDeductionAnnual, slabs, cessRate, rebateLimitAnnual, rebateMaxAmount,
                rebateMarginalRelief, oldRebateLimitAnnual, oldRebateMaxAmount, oldStandardDeductionAnnual, oldSlabs,
                surchargeSlabs, oldSurchargeSlabs, marginalRelief, seniorBasicExemptionAnnual,
                verySeniorBasicExemptionAnnual, v);
    }
}
