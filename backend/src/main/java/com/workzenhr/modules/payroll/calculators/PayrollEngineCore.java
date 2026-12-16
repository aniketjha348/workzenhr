package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.math.MathContext;

/**
 * Port of {@code payroll-engine-core.ts}: {@code computePayslip}. Pure
 * calculator — the future {@code PayrollRunServiceImpl} will call
 * {@link #computePayslip(ComputePayslipInput)} per employee; no service,
 * repository or persistence concerns live here.
 *
 * <p><b>Rounding (per TS file, do not unify):</b> earnings, PF, EDLI, gratuity,
 * statutory bonus, LWF and other deductions use whole-rupee
 * {@link PayrollEngineShared#round(BigDecimal)} (TS {@code round}); ESI shares
 * use {@code Math.ceil} ({@link PayrollEngineShared#ceil(BigDecimal)}, Rule
 * 19(1) round-up); TDS delegates to {@link PayrollEngineTds} which rounds once
 * to whole rupees at the end. There is no paise rounding in this pipeline
 * except inside the Chapter VI-A caps (see {@link ChapterVIACalculator}).</p>
 *
 * <p>Contract: {@code config} should be normalised
 * ({@code PayrollEngineConfig.normalizeRuleConfig}). Null config sections are
 * treated as disabled/0 here (a Java-side guard; TS would throw on a missing
 * section or yield NaN on a missing rate).</p>
 */
public final class PayrollEngineCore {

    private PayrollEngineCore() {
    }

    /** TS {@code computePayslip(input)}. */
    public static PayslipComputation computePayslip(ComputePayslipInput input) {
        PayrollRuleConfig config = input.config();
        int safeWorkingDays = input.workingDays() > 0 ? input.workingDays() : 1;
        BigDecimal workingBd = BigDecimal.valueOf(safeWorkingDays);
        BigDecimal paidSafe = PayrollEngineShared.orZero(input.paidDays())
                .max(BigDecimal.ZERO).min(workingBd);
        BigDecimal ratio = paidSafe.divide(workingBd, MathContext.DECIMAL128);

        PayrollEngineEarnings.EarningsBases bases =
                PayrollEngineEarnings.computeEarningsBases(input.salary(), input.components(), ratio);
        BigDecimal basic = bases.basic();
        BigDecimal hra = bases.hra();
        BigDecimal gross = bases.gross();
        BigDecimal pfBase = bases.pfBase();
        BigDecimal esiBase = bases.esiBase();

        // --- Provident Fund -------------------------------------------------
        // Wages-50% floor (both modes): pfBaseWages = max(pfBase, round(0.5*gross))
        // when enabled. Task 10 (C1): pfWages itself is capped at the wage
        // ceiling (no voluntary higher-wage election exists anywhere), so both
        // 12% shares are charged on min(pfBaseWages, ceiling).
        // R4 ceiling semantics (fix round 1, comment only — preserved behaviour):
        // a positive ceiling caps shares + EPS wage + EDLI together
        // (epsWages = min(pfWages, ceiling), EDLI on epsWages); a ceiling of
        // null/0 is the uncapped escape hatch for the PF *shares* only
        // (pfWages = pfBaseWages) while the EPS/EDLI wage base stays 0
        // (min(pfWages, orZero(ceiling))) exactly as before this fix.
        // INTERIM (Workstream 1, option b): this blunt aggregate floor is the
        // pre-per-component-classification form of the Labour-Codes wages rule.
        // The denominator is gross earnings only (not total remuneration =
        // gross + employer EPF + employer NPS) and there is no conditional-pool
        // spread cap. Per-component Always/Conditional/Exclude needs a tri-state
        // salary-component field (schema/API) beyond the boolean wage flags —
        // deferred, see Wages50Config. The same floor is applied to the ESI
        // base below (the Codes wages figure governs both levies; in legacy
        // mode esiBase == gross so the ESI floor is a no-op there).
        boolean wages50Enabled = config != null && config.wages50() != null && config.wages50().isEnabled();
        BigDecimal wages50Floor = wages50Enabled
                ? PayrollEngineShared.round(new BigDecimal("0.5").multiply(gross))
                : BigDecimal.ZERO;
        BigDecimal pfBaseWages = pfBase.max(wages50Floor);
        BigDecimal pfWages = BigDecimal.ZERO;
        BigDecimal epsWages = BigDecimal.ZERO;
        BigDecimal pfEmployee = BigDecimal.ZERO;
        BigDecimal employerPf = BigDecimal.ZERO;
        BigDecimal edli = BigDecimal.ZERO;
        PfConfig pfCfg = config == null ? null : config.pf();
        boolean pfExempt = Boolean.TRUE.equals(input.pfExempt());
        if (pfCfg != null && pfCfg.isEnabled() && pfBaseWages.signum() > 0 && !pfExempt) {
            BigDecimal ceiling = pfCfg.wageCeilingMonthly();
            pfWages = ceiling != null && ceiling.signum() > 0
                    ? pfBaseWages.min(ceiling)
                    : pfBaseWages;
            epsWages = pfWages.min(PayrollEngineShared.orZero(pfCfg.wageCeilingMonthly()));
            pfEmployee = PayrollEngineShared.round(pfWages.multiply(PayrollEngineShared.orZero(pfCfg.employeeRate())));
            // EPS share is a diversion of employer PF, not an addition.
            employerPf = PayrollEngineShared.round(pfWages.multiply(PayrollEngineShared.orZero(pfCfg.employerRate())));
            edli = PayrollEngineShared.round(epsWages.multiply(PayrollEngineShared.EDLI_RATE));
        }

        // --- ESI ------------------------------------------------------------
        // Only under the gross threshold; both shares round UP (Math.ceil).
        BigDecimal esiWages = BigDecimal.ZERO;
        BigDecimal esiEmployee = BigDecimal.ZERO;
        BigDecimal employerEsi = BigDecimal.ZERO;
        EsiConfig esiCfg = config == null ? null : config.esi();
        // Same wages-50% floor as PF (see PF note above): eligibility and both
        // shares are tested/charged on the floored wage, so a floored wage
        // above the threshold pays no ESI at all.
        BigDecimal esiBaseWages = esiBase.max(wages50Floor);
        if (esiCfg != null && esiCfg.isEnabled() && esiBaseWages.signum() > 0
                && esiCfg.grossThresholdMonthly() != null
                && esiBaseWages.compareTo(esiCfg.grossThresholdMonthly()) <= 0) {
            esiWages = esiBaseWages;
            esiEmployee = PayrollEngineShared.ceil(esiBaseWages.multiply(PayrollEngineShared.orZero(esiCfg.employeeRate())));
            employerEsi = PayrollEngineShared.ceil(esiBaseWages.multiply(PayrollEngineShared.orZero(esiCfg.employerRate())));
        }

        // --- Professional Tax ------------------------------------------------
        BigDecimal professionalTax = BigDecimal.ZERO;
        ProfessionalTaxConfig ptCfg = config == null ? null : config.professionalTax();
        if (ptCfg != null && ptCfg.isEnabled()) {
            BigDecimal amount = PayrollEngineTax.ptFor(gross, ptCfg.slabs());
            if (input.periodMonth() != null && input.periodMonth() == 2) {
                amount = StatutoryPresetsPt.februaryPtAmount(amount, ptCfg.slabs(), ptCfg.februaryAmount());
            }
            if (ptCfg.annualCap() != null && amount.signum() > 0) {
                BigDecimal ytdPt = input.ytd() == null ? null : input.ytd().pt();
                BigDecimal capRemaining = PayrollEngineShared.maxZero(
                        PayrollEngineShared.nonNeg(ptCfg.annualCap()).subtract(PayrollEngineShared.nonNeg(ytdPt)));
                amount = amount.min(capRemaining);
            }
            professionalTax = amount;
        }

        // --- Labour Welfare Fund ----------------------------------------------
        // FLAT monthly amounts, NO proration in v1. Amounts are tenant config
        // data only (no statutory preset ships; NEEDS-CA-VERIFICATION).
        LwfConfig lwfCfg = config == null ? null : config.lwf();
        BigDecimal lwf = lwfCfg != null && lwfCfg.isEnabled()
                ? PayrollEngineShared.round(PayrollEngineShared.nonNeg(lwfCfg.employeeMonthly()))
                : BigDecimal.ZERO;
        BigDecimal lwfEmployer = lwfCfg != null && lwfCfg.isEnabled()
                ? PayrollEngineShared.round(PayrollEngineShared.nonNeg(lwfCfg.employerMonthly()))
                : BigDecimal.ZERO;

        // --- TDS ---------------------------------------------------------------
        BigDecimal tds = PayrollEngineTds.computeTds(new ComputeTdsInput(
                config, gross, basic, hra, professionalTax, input.ytd(), input.taxProfile(),
                input.taxProfile() == null ? BigDecimal.ZERO : input.taxProfile().fbpExemptAnnual()));

        BigDecimal otherDeductions = PayrollEngineShared.round(
                        PayrollEngineShared.nonNeg(input.otherDeductions()))
                .add(bases.componentDeductions());
        BigDecimal totalDeductions = pfEmployee.add(esiEmployee).add(tds).add(professionalTax).add(lwf).add(otherDeductions);
        BigDecimal net = gross.subtract(totalDeductions);

        // --- Gratuity provision --------------------------------------------------
        GratuityConfig gratuityCfg = config == null ? null : config.gratuity();
        BigDecimal gratuityProvision = gratuityCfg != null && gratuityCfg.isEnabled() && basic.signum() > 0
                ? PayrollEngineShared.round(basic.multiply(PayrollEngineShared.orZero(gratuityCfg.provisionRate())))
                : BigDecimal.ZERO;

        // --- Statutory bonus (monthly accrual at the minimum rate) ----------------
        // Eligibility tested on the UNPRORATED wage (bonusWageFull); amount is the
        // capped unprorated wage x rate x proration ratio (ratio applied once).
        BigDecimal statutoryBonus = BigDecimal.ZERO;
        StatutoryBonusConfig sb = config == null ? null : config.statutoryBonus();
        if (sb != null && sb.isEnabled() && bases.basicFull().signum() > 0
                && sb.eligibilityWageMonthly() != null
                && bases.bonusWageFull().compareTo(sb.eligibilityWageMonthly()) <= 0) {
            BigDecimal cappedWage = sb.calculationWageCapMonthly() == null
                    ? bases.bonusWageFull()
                    : bases.bonusWageFull().min(sb.calculationWageCapMonthly());
            BigDecimal bonusBase = cappedWage.multiply(ratio);
            statutoryBonus = PayrollEngineShared.round(
                    bonusBase.multiply(PayrollEngineShared.orZero(sb.minRate())));
        }

        BigDecimal lopDays = input.payableDays() != null
                ? PayrollEngineShared.orZero(input.payableDays()).min(workingBd).subtract(paidSafe).max(BigDecimal.ZERO)
                : workingBd.subtract(paidSafe);

        return new PayslipComputation(
                safeWorkingDays,
                paidSafe,
                lopDays,
                basic,
                hra,
                bases.allowances(),
                bases.variablePay(),
                gross,
                pfEmployee,
                esiEmployee,
                tds,
                professionalTax,
                lwf,
                lwfEmployer,
                otherDeductions,
                totalDeductions,
                net,
                employerPf,
                employerEsi,
                pfWages,
                epsWages,
                esiWages,
                edli,
                gratuityProvision,
                statutoryBonus,
                bases.employerContributions());
    }
}
