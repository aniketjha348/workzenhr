package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/**
 * Pure contractor-pay calculator (Wave R4 foundation; Zoho Y14 contractor
 * parity): monthly TDS under Income-tax Act 2025 §393 (former §194J) plus
 * the optional EPF/ESI enrolment a contractor profile may switch on.
 * IO-free and deterministic like the employee-engine calculators.
 *
 * <p><b>TDS rules (this slice's chosen semantics, pinned by tests):</b></p>
 * <ul>
 *   <li>Section {@code NONE} (or null) → TDS 0. An override never resurrects
 *       TDS on a NONE section — NONE is an explicit opt-out.</li>
 *   <li>Annualization test: annualized pay = monthly gross × 12. At or below
 *       {@link #ANNUAL_THRESHOLD_INR} (₹50,000) TDS is 0 regardless of section
 *       <em>or override</em> (Zoho's "None ≤ ₹50k/yr" option, generalized to
 *       both 194J sections). Above the threshold the flat rate applies to
 *       the FULL monthly gross — there is no excess-only/slab taxation.</li>
 *   <li>Rate above the threshold: the contractor's {@code tdsRateOverride}
 *       (fraction) when present, else the section rate — Technical 2%,
 *       Professional 10% ({@link ContractorTdsSection}).</li>
 * </ul>
 *
 * <p><b>Simplifications (documented, revisited when off-cycle contractor
 * payouts land):</b> the annualization uses the current monthly rate × 12,
 * not actual year-to-date contractor payments, so a mid-year rate change
 * re-tests against the new rate; no PAN-non-furnishing higher-rate rule
 * (§206AA), no surcharge/cess, and no PT/LWF/gratuity/statutory-bonus —
 * contractors in the Zoho model get TDS plus optional EPF/ESI only.</p>
 *
 * <p><b>EPF/ESI toggles:</b> when enabled, gross is the wage base as-is
 * (simplification: there is no basic-% split and no wages-50% floor to apply
 * — {@code max(gross, ½·gross) = gross}). Rates, the PF wage ceiling and the
 * ESI gross threshold are imported from the normalized preset/pack config
 * ({@link PayrollEngineConfig}) — never duplicated here. PF mirrors the
 * employee engine exactly (Task 10, C1): pfWages capped at the ceiling
 * (0/null ceiling = uncapped escape hatch for the shares), employee/employer
 * shares on capped wages (whole-rupee round), EPS wages = min(pfWages,
 * ceiling), EDLI on EPS wages.
 * ESI mirrors the engine: eligible only at/below the preset gross threshold,
 * both shares ceil'd. The preset pack's own pf/esi {@code enabled} flags are
 * NOT consulted — the per-contractor toggle is the gate (an employer who
 * enrolled a contractor computes EPF even if the pack toggle is off).</p>
 *
 * <p><b>Rounding mirrors the engine:</b> TDS and PF use whole-rupee
 * {@link PayrollEngineShared#round}; ESI uses {@link PayrollEngineShared#ceil}.
 * Net = gross − (TDS + employee PF + employee ESI).</p>
 */
public final class ContractorTdsCalculator {

    /** ₹50,000/yr annualization threshold at/below which TDS is nil (see class javadoc). */
    public static final BigDecimal ANNUAL_THRESHOLD_INR = new BigDecimal("50000");

    private static final BigDecimal MONTHS_PER_YEAR = new BigDecimal("12");

    private ContractorTdsCalculator() {
    }

    /** Computes one contractor month; a {@code null} input yields an all-zero NONE computation. */
    public static ContractorPayComputation compute(ContractorPayInput input) {
        if (input == null) {
            return zero(ContractorTdsSection.NONE);
        }
        BigDecimal gross = PayrollEngineShared.nonNeg(input.monthlyGross());
        ContractorTdsSection section = input.tdsSection() == null ? ContractorTdsSection.NONE : input.tdsSection();
        BigDecimal annualized = gross.multiply(MONTHS_PER_YEAR);

        // --- TDS (§393/194J flat rate, ₹50k/yr annualization exemption) ---
        BigDecimal tdsRate = BigDecimal.ZERO;
        boolean thresholdExempt = false;
        BigDecimal tds = BigDecimal.ZERO;
        if (section != ContractorTdsSection.NONE) {
            if (annualized.compareTo(ANNUAL_THRESHOLD_INR) <= 0) {
                thresholdExempt = true;
            } else {
                // Defensive clamp: a stored override outside [0,1] (service
                // layer validates) must never deduct more than the gross.
                BigDecimal rate = input.tdsRateOverride() != null
                        ? PayrollEngineShared.nonNeg(input.tdsRateOverride()).min(BigDecimal.ONE)
                        : section.rate();
                tdsRate = rate;
                tds = PayrollEngineShared.round(gross.multiply(rate)).min(gross);
            }
        }

        // --- Optional EPF (preset rates/ceiling from the normalized config) ---
        PayrollRuleConfig config = input.config() != null
                ? input.config()
                : PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG;
        BigDecimal pfWages = BigDecimal.ZERO;
        BigDecimal epsWages = BigDecimal.ZERO;
        BigDecimal pfEmployee = BigDecimal.ZERO;
        BigDecimal employerPf = BigDecimal.ZERO;
        BigDecimal edli = BigDecimal.ZERO;
        PfConfig pfCfg = config.pf();
        if (input.epfEnabled() && pfCfg != null && gross.signum() > 0) {
            BigDecimal ceiling = pfCfg.wageCeilingMonthly();
            pfWages = ceiling != null && ceiling.signum() > 0 ? gross.min(ceiling) : gross;
            epsWages = pfWages.min(PayrollEngineShared.orZero(pfCfg.wageCeilingMonthly()));
            pfEmployee = PayrollEngineShared.round(pfWages.multiply(PayrollEngineShared.orZero(pfCfg.employeeRate())));
            employerPf = PayrollEngineShared.round(pfWages.multiply(PayrollEngineShared.orZero(pfCfg.employerRate())));
            edli = PayrollEngineShared.round(epsWages.multiply(PayrollEngineShared.EDLI_RATE));
        }

        // --- Optional ESI (preset rates/threshold, ceil rounding) ---
        BigDecimal esiWages = BigDecimal.ZERO;
        BigDecimal esiEmployee = BigDecimal.ZERO;
        BigDecimal employerEsi = BigDecimal.ZERO;
        EsiConfig esiCfg = config.esi();
        if (input.esiEnabled() && esiCfg != null && gross.signum() > 0
                && esiCfg.grossThresholdMonthly() != null
                && gross.compareTo(esiCfg.grossThresholdMonthly()) <= 0) {
            esiWages = gross;
            esiEmployee = PayrollEngineShared.ceil(gross.multiply(PayrollEngineShared.orZero(esiCfg.employeeRate())));
            employerEsi = PayrollEngineShared.ceil(gross.multiply(PayrollEngineShared.orZero(esiCfg.employerRate())));
        }

        BigDecimal totalDeductions = tds.add(pfEmployee).add(esiEmployee);
        return new ContractorPayComputation(
                gross, annualized, section, tdsRate, thresholdExempt, tds,
                pfEmployee, pfWages, epsWages, employerPf, edli,
                esiEmployee, esiWages, employerEsi,
                totalDeductions, gross.subtract(totalDeductions));
    }

    private static ContractorPayComputation zero(ContractorTdsSection section) {
        BigDecimal z = BigDecimal.ZERO;
        return new ContractorPayComputation(z, z, section, z, false, z, z, z, z, z, z, z, z, z, z, z);
    }
}
