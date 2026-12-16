package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/**
 * Port of {@code ChapterVIADeclarationOptions} in {@code chapter-vi-a-caps.ts}.
 * {@code regime} is "NEW"|"OLD" (TS {@code TaxRegime}); anything else behaves
 * as NEW, mirroring the TS {@code regime === "OLD"} checks. Nullable fields
 * mirror TS optional fields.
 */
public record ChapterVIAOptions(
        ChapterVIACaps caps,
        String regime,
        Boolean isSeniorSelf,
        Boolean areParentsSenior,
        BigDecimal basicPlusDAAnnual,
        Boolean isGovernmentEmployee,
        BigDecimal grossTotalIncomeAnnual) {

    public static ChapterVIAOptions of(String regime) {
        return new ChapterVIAOptions(null, regime, null, null, null, null, null);
    }

    /** TS {@code TaxRegime} helper: whether this options object is OLD regime. */
    public boolean isOldRegime() {
        return "OLD".equals(regime);
    }

    public ChapterVIAOptions withCaps(ChapterVIACaps v) {
        return new ChapterVIAOptions(v, regime, isSeniorSelf, areParentsSenior, basicPlusDAAnnual, isGovernmentEmployee, grossTotalIncomeAnnual);
    }

    public ChapterVIAOptions withIsSeniorSelf(Boolean v) {
        return new ChapterVIAOptions(caps, regime, v, areParentsSenior, basicPlusDAAnnual, isGovernmentEmployee, grossTotalIncomeAnnual);
    }

    public ChapterVIAOptions withAreParentsSenior(Boolean v) {
        return new ChapterVIAOptions(caps, regime, isSeniorSelf, v, basicPlusDAAnnual, isGovernmentEmployee, grossTotalIncomeAnnual);
    }

    public ChapterVIAOptions withBasicPlusDAAnnual(BigDecimal v) {
        return new ChapterVIAOptions(caps, regime, isSeniorSelf, areParentsSenior, v, isGovernmentEmployee, grossTotalIncomeAnnual);
    }

    public ChapterVIAOptions withIsGovernmentEmployee(Boolean v) {
        return new ChapterVIAOptions(caps, regime, isSeniorSelf, areParentsSenior, basicPlusDAAnnual, v, grossTotalIncomeAnnual);
    }

    public ChapterVIAOptions withGrossTotalIncomeAnnual(BigDecimal v) {
        return new ChapterVIAOptions(caps, regime, isSeniorSelf, areParentsSenior, basicPlusDAAnnual, isGovernmentEmployee, v);
    }
}
