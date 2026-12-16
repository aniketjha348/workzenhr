package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/**
 * One contractor month computed by {@link ContractorTdsCalculator}.
 *
 * <p>Money mirrors the employee engine's whole-rupee outputs (PF/TDS round,
 * ESI ceil) — see the calculator javadoc. {@code pfWages} is the actual wage
 * base (the full monthly gross when EPF is enabled); {@code epsWages} is the
 * part capped at the preset PF ceiling, on which EDLI is charged.
 * {@code thresholdExempt} records that the ₹50,000/yr annualization test
 * zeroed the TDS. Employer cost contribution for unified-run totals is
 * {@code gross + employerPf + employerEsi + edli} (the same shape
 * {@code PayrollEngineSummary.summarizePayslips} uses for employees).</p>
 */
public record ContractorPayComputation(
        BigDecimal gross,
        BigDecimal annualizedGross,
        ContractorTdsSection tdsSection,
        BigDecimal tdsRateApplied,
        boolean thresholdExempt,
        BigDecimal tds,
        BigDecimal pfEmployee,
        BigDecimal pfWages,
        BigDecimal epsWages,
        BigDecimal employerPf,
        BigDecimal edli,
        BigDecimal esiEmployee,
        BigDecimal esiWages,
        BigDecimal employerEsi,
        BigDecimal totalDeductions,
        BigDecimal net) {

    /** Employer-cost addition this payslip contributes to a unified run total. */
    public BigDecimal employerCost() {
        return PayrollEngineShared.orZero(gross)
                .add(PayrollEngineShared.orZero(employerPf))
                .add(PayrollEngineShared.orZero(employerEsi))
                .add(PayrollEngineShared.orZero(edli));
    }
}
