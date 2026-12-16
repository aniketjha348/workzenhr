package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Port of the TS {@code taxProfile} object in {@code payroll-engine-core.ts} /
 * {@code payroll-engine-tds.ts} ({@code ComputeTdsInput.taxProfile}): employee
 * tax profile for the FY. {@code regime} is "NEW"|"OLD"; anything else behaves
 * as NEW (TS {@code regime === "OLD"} checks).
 *
 * <p><b>Null vs empty {@code declarations} matters:</b> TS re-caps Chapter VI-A
 * from raw declarations whenever {@code declarations} is present — including
 * an empty object, which allows ₹0 and ignores {@code chapterVIAAnnual}.
 * {@code null} here = absent (fall back to the pre-summed
 * {@code chapterVIAAnnual} for OLD, 0 for NEW); an empty map = present.</p>
 *
 * <p><b>FBP exemption (Wave S1, additive):</b> {@code fbpExemptAnnual} is the
 * annualised tax-exempt Flexible Benefit amount (REIMBURSEMENT-category FBP
 * heads paid inside gross; see {@code FbpCalculator} + the run assembler,
 * which feeds the current month's prorated exempt total × 12 — a documented
 * approximation). It subtracts from taxable income beside the HRA exemption
 * in {@link PayrollEngineTds}, in BOTH regimes. Null/negative reads as
 * {@code ZERO} ("no FBP exemption"), so every pre-S1 construction (the
 * twelve-arg compatibility constructor below) keeps byte-identical TDS.</p>
 */
public record TaxProfileInput(
        String regime,
        BigDecimal rentPaidAnnual,
        boolean metroCity,
        BigDecimal chapterVIAAnnual,
        Map<String, BigDecimal> declarations,
        Boolean isSeniorSelf,
        Boolean isVerySeniorSelf,
        BigDecimal specialRateIncomeAnnual,
        BigDecimal priorEmployerIncome,
        BigDecimal priorEmployerTds,
        BigDecimal housePropertyLoss,
        BigDecimal otherIncome,
        BigDecimal fbpExemptAnnual) {

    public TaxProfileInput {
        declarations = declarations == null ? null : Map.copyOf(declarations);
        fbpExemptAnnual = PayrollEngineShared.maxZero(PayrollEngineShared.orZero(fbpExemptAnnual));
    }

    /** Pre-S1 twelve-arg shape: no FBP exemption (defaults to ZERO). */
    public TaxProfileInput(String regime, BigDecimal rentPaidAnnual, boolean metroCity,
                           BigDecimal chapterVIAAnnual, Map<String, BigDecimal> declarations,
                           Boolean isSeniorSelf, Boolean isVerySeniorSelf,
                           BigDecimal specialRateIncomeAnnual, BigDecimal priorEmployerIncome,
                           BigDecimal priorEmployerTds, BigDecimal housePropertyLoss,
                           BigDecimal otherIncome) {
        this(regime, rentPaidAnnual, metroCity, chapterVIAAnnual, declarations, isSeniorSelf,
                isVerySeniorSelf, specialRateIncomeAnnual, priorEmployerIncome, priorEmployerTds,
                housePropertyLoss, otherIncome, BigDecimal.ZERO);
    }

    public boolean isOldRegime() {
        return "OLD".equals(regime);
    }

    /** Zeroed profile for a regime (declarations absent). */
    public static TaxProfileInput empty(String regime) {
        return new TaxProfileInput(regime, BigDecimal.ZERO, false, BigDecimal.ZERO, null,
                null, null, null, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, null,
                BigDecimal.ZERO);
    }

    public TaxProfileInput withDeclarations(Map<String, BigDecimal> v) {
        return new TaxProfileInput(regime, rentPaidAnnual, metroCity, chapterVIAAnnual, v,
                isSeniorSelf, isVerySeniorSelf, specialRateIncomeAnnual, priorEmployerIncome,
                priorEmployerTds, housePropertyLoss, otherIncome, fbpExemptAnnual);
    }

    public TaxProfileInput withSeniorFlags(Boolean senior, Boolean verySenior) {
        return new TaxProfileInput(regime, rentPaidAnnual, metroCity, chapterVIAAnnual, declarations,
                senior, verySenior, specialRateIncomeAnnual, priorEmployerIncome,
                priorEmployerTds, housePropertyLoss, otherIncome, fbpExemptAnnual);
    }

    public TaxProfileInput withOtherIncome(BigDecimal v) {
        return new TaxProfileInput(regime, rentPaidAnnual, metroCity, chapterVIAAnnual, declarations,
                isSeniorSelf, isVerySeniorSelf, specialRateIncomeAnnual, priorEmployerIncome,
                priorEmployerTds, housePropertyLoss, v, fbpExemptAnnual);
    }

    public TaxProfileInput withRentPaidAnnual(BigDecimal v) {
        return new TaxProfileInput(regime, v, metroCity, chapterVIAAnnual, declarations,
                isSeniorSelf, isVerySeniorSelf, specialRateIncomeAnnual, priorEmployerIncome,
                priorEmployerTds, housePropertyLoss, otherIncome, fbpExemptAnnual);
    }

    public TaxProfileInput withMetroCity(boolean v) {
        return new TaxProfileInput(regime, rentPaidAnnual, v, chapterVIAAnnual, declarations,
                isSeniorSelf, isVerySeniorSelf, specialRateIncomeAnnual, priorEmployerIncome,
                priorEmployerTds, housePropertyLoss, otherIncome, fbpExemptAnnual);
    }

    public TaxProfileInput withChapterVIAAnnual(BigDecimal v) {
        return new TaxProfileInput(regime, rentPaidAnnual, metroCity, v, declarations,
                isSeniorSelf, isVerySeniorSelf, specialRateIncomeAnnual, priorEmployerIncome,
                priorEmployerTds, housePropertyLoss, otherIncome, fbpExemptAnnual);
    }

    public TaxProfileInput withFbpExemptAnnual(BigDecimal v) {
        return new TaxProfileInput(regime, rentPaidAnnual, metroCity, chapterVIAAnnual, declarations,
                isSeniorSelf, isVerySeniorSelf, specialRateIncomeAnnual, priorEmployerIncome,
                priorEmployerTds, housePropertyLoss, otherIncome, v);
    }
}
