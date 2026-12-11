package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.List;

/**
 * Port of {@code payroll-engine-tds.ts}: annualised TDS estimate with YTD
 * true-up. (Inventory P1 #22, ported here because the P0 engine core calls it
 * on every payslip; porting it without Chapter VI-A was not viable — see
 * {@link ChapterVIACalculator}.)
 *
 * <p><b>Rounding:</b> mirrors TS — the annual tax (slab tax after rebate and
 * surcharge, plus cess) is unrounded until the final whole-rupee
 * {@link PayrollEngineShared#round(BigDecimal)} (TS {@code round(annualTax/12)}
 * or the YTD true-up division). No paise rounding anywhere in this file.</p>
 *
 * <p>Null config numeric fields fall back exactly where TS uses {@code ??} to
 * the shipped {@link PayrollEngineConfig#DEFAULT_PAYROLL_RULE_CONFIG}; where TS
 * would produce NaN on an un-normalised config (e.g. a missing cessRate), this
 * port treats the value as 0 — normalised configs (the engine's contract)
 * always carry these fields, so oracle behaviour is unchanged.</p>
 */
public final class PayrollEngineTds {

    private PayrollEngineTds() {
    }

    /** TS {@code computeTds(input)}. */
    public static BigDecimal computeTds(ComputeTdsInput input) {
        if (input == null || input.config() == null || input.config().tds() == null
                || !input.config().tds().isEnabled()) {
            return BigDecimal.ZERO;
        }
        TdsConfig tdsCfg = input.config().tds();
        BigDecimal gross = PayrollEngineShared.orZero(input.gross());
        BigDecimal basic = PayrollEngineShared.orZero(input.basic());
        BigDecimal hra = PayrollEngineShared.orZero(input.hra());
        BigDecimal professionalTax = PayrollEngineShared.orZero(input.professionalTax());
        if (gross.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        YtdContext ytd = input.ytd();
        int remainingMonths = ytd != null
                ? Math.max(1, Math.min(12, ytd.remainingMonths()))
                : 12;
        BigDecimal remaining = BigDecimal.valueOf(remainingMonths);
        TaxProfileInput profile = input.taxProfile();
        boolean isOld = profile != null && profile.isOldRegime();

        BigDecimal annualGross = ytd != null
                ? PayrollEngineShared.orZero(ytd.gross()).add(gross.multiply(remaining))
                : gross.multiply(BigDecimal.valueOf(12));
        BigDecimal annualBasic = ytd != null
                ? PayrollEngineShared.orZero(ytd.basic()).add(basic.multiply(remaining))
                : basic.multiply(BigDecimal.valueOf(12));
        BigDecimal annualHra = ytd != null
                ? PayrollEngineShared.orZero(ytd.hra()).add(hra.multiply(remaining))
                : hra.multiply(BigDecimal.valueOf(12));

        BigDecimal hraExempt = BigDecimal.ZERO;
        if (isOld && profile != null) {
            BigDecimal rentOver10PctBasic = PayrollEngineShared.maxZero(
                    PayrollEngineShared.orZero(profile.rentPaidAnnual())
                            .subtract(new BigDecimal("0.1").multiply(annualBasic)));
            BigDecimal basicPctCap = annualBasic.multiply(
                    new BigDecimal(profile.metroCity() ? "0.5" : "0.4"));
            hraExempt = PayrollEngineShared.maxZero(
                    annualHra.min(rentOver10PctBasic).min(basicPctCap));
        }
        // Wave S1 FBP exemption: annualised REIMBURSEMENT-head amount paid
        // inside gross (assembler feeds prorated-exempt x 12 via the tax
        // profile; PayrollEngineCore threads it onto ComputeTdsInput). The
        // profile fallback keeps direct ComputeTdsInput constructions on the
        // pre-S1 seven-arg shape honest when only the profile carries it.
        // Subtracted beside hraExempt below (GTI estimate + taxable income),
        // in BOTH regimes; zero when absent, so no-FBP TDS is unchanged.
        BigDecimal fbpExempt = PayrollEngineShared.maxZero(
                PayrollEngineShared.orZero(input.fbpExemptAnnual()));
        if (fbpExempt.signum() == 0 && profile != null) {
            fbpExempt = PayrollEngineShared.maxZero(
                    PayrollEngineShared.orZero(profile.fbpExemptAnnual()));
        }
        BigDecimal ptAnnual = isOld
                ? PayrollEngineShared.orZero(ytd == null ? null : ytd.pt())
                        .add(professionalTax.multiply(remaining))
                : BigDecimal.ZERO;

        TdsConfig def = PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG.tds();
        BigDecimal standardDeduction = isOld
                ? firstNonNull(tdsCfg.oldStandardDeductionAnnual(), def.oldStandardDeductionAnnual(), BigDecimal.ZERO)
                : PayrollEngineShared.orZero(tdsCfg.standardDeductionAnnual());

        BigDecimal chapterVIA;
        if (profile != null && profile.declarations() != null) {
            // GTI estimate mirrors Form 16 (annual gross less HRA exemption,
            // standard deduction and PT, plus other/prior income less HP loss).
            BigDecimal gti = annualGross
                    .subtract(hraExempt)
                    .subtract(fbpExempt)
                    .subtract(standardDeduction)
                    .subtract(ptAnnual)
                    .add(PayrollEngineShared.orZero(profile.priorEmployerIncome()))
                    .add(PayrollEngineShared.orZero(profile.otherIncome()))
                    .subtract(PayrollEngineShared.orZero(profile.housePropertyLoss()));
            ChapterVIAOptions options = new ChapterVIAOptions(
                    tdsCfg.chapterVIACaps(),
                    isOld ? "OLD" : "NEW",
                    profile.isSeniorSelf(),
                    null,
                    annualBasic,
                    null,
                    gti);
            chapterVIA = ChapterVIACalculator.computeChapterVIADeductions(profile.declarations(), options).allowed();
        } else if (isOld) {
            chapterVIA = PayrollEngineShared.maxZero(
                    PayrollEngineShared.orZero(profile == null ? null : profile.chapterVIAAnnual()));
        } else {
            chapterVIA = BigDecimal.ZERO;
        }

        List<TaxSlab> baseSlabs = isOld
                ? firstNonNullList(tdsCfg.oldSlabs(), def.oldSlabs(), tdsCfg.slabs())
                : tdsCfg.slabs();
        List<TaxSlab> taxSlabs = baseSlabs;
        if (isOld && profile != null
                && (Boolean.TRUE.equals(profile.isSeniorSelf()) || Boolean.TRUE.equals(profile.isVerySeniorSelf()))) {
            AgeBand band = Boolean.TRUE.equals(profile.isVerySeniorSelf())
                    ? AgeBand.VERY_SENIOR : AgeBand.SENIOR;
            taxSlabs = ChapterVIACalculator.slabsForAgeBand(baseSlabs, band,
                    tdsCfg.seniorBasicExemptionAnnual(), tdsCfg.verySeniorBasicExemptionAnnual());
        }

        BigDecimal taxable = PayrollEngineShared.maxZero(
                annualGross
                        .subtract(standardDeduction)
                        .subtract(hraExempt)
                        .subtract(fbpExempt)
                        .subtract(chapterVIA)
                        .subtract(ptAnnual)
                        .subtract(PayrollEngineShared.orZero(profile == null ? null : profile.housePropertyLoss()))
                        .add(PayrollEngineShared.orZero(profile == null ? null : profile.priorEmployerIncome()))
                        .add(PayrollEngineShared.orZero(profile == null ? null : profile.otherIncome())));

        List<TaxSlab> surchargeSlabs = isOld
                ? firstNonNullList(tdsCfg.oldSurchargeSlabs(), def.oldSurchargeSlabs(), List.of())
                : firstNonNullList(tdsCfg.surchargeSlabs(), def.surchargeSlabs(), List.of());
        BigDecimal rebateLimit = isOld
                ? firstNonNull(tdsCfg.oldRebateLimitAnnual(), def.oldRebateLimitAnnual(), BigDecimal.ZERO)
                : firstNonNull(tdsCfg.rebateLimitAnnual(), def.rebateLimitAnnual(), BigDecimal.ZERO);
        BigDecimal rebateMax = isOld
                ? firstNonNull(tdsCfg.oldRebateMaxAmount(), def.oldRebateMaxAmount(), BigDecimal.ZERO)
                : firstNonNull(tdsCfg.rebateMaxAmount(), def.rebateMaxAmount(), BigDecimal.ZERO);

        BigDecimal taxAfterRebate = PayrollEngineTax.applyRebate(
                taxable,
                PayrollEngineTax.progressiveTax(taxable, taxSlabs),
                rebateLimit, rebateMax,
                !isOld && !Boolean.FALSE.equals(tdsCfg.rebateMarginalRelief()),
                profile == null ? null : profile.specialRateIncomeAnnual()).tax();
        BigDecimal taxWithSurcharge = PayrollEngineTax.applySurcharge(
                taxable, taxAfterRebate, taxSlabs, surchargeSlabs,
                !Boolean.FALSE.equals(tdsCfg.marginalRelief())).tax();
        BigDecimal annualTax = taxWithSurcharge.multiply(
                BigDecimal.ONE.add(PayrollEngineShared.orZero(tdsCfg.cessRate())));

        if (ytd != null) {
            BigDecimal remainingLiability = annualTax
                    .subtract(PayrollEngineShared.orZero(ytd.tds()))
                    .subtract(PayrollEngineShared.orZero(profile == null ? null : profile.priorEmployerTds()));
            return PayrollEngineShared.maxZero(PayrollEngineShared.round(
                    remainingLiability.divide(remaining, MathContext.DECIMAL128)));
        }
        return PayrollEngineShared.round(annualTax.divide(BigDecimal.valueOf(12), MathContext.DECIMAL128));
    }

    private static BigDecimal firstNonNull(BigDecimal a, BigDecimal b, BigDecimal fallback) {
        if (a != null) {
            return a;
        }
        return b != null ? b : fallback;
    }

    private static List<TaxSlab> firstNonNullList(List<TaxSlab> a, List<TaxSlab> b, List<TaxSlab> fallback) {
        if (a != null) {
            return a;
        }
        return b != null ? b : fallback;
    }
}
