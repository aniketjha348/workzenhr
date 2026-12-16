package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/**
 * Port of the {@code PayslipComputation} interface in {@code payroll-engine-shared.ts}.
 *
 * <p><b>Rounding:</b> in TS every money field here is a JS {@code number} produced
 * by whole-rupee {@code Math.round} (see {@link PayrollEngineShared#round(BigDecimal)})
 * — this port mirrors that per file, it does NOT round to paise. Fields are
 * {@link BigDecimal} with scale 0 from {@code computePayslip}; manual fixtures may
 * carry any scale, comparisons in callers should be scale-insensitive
 * ({@code compareTo}).</p>
 *
 * <p>{@code lwf}, {@code lwfEmployer} and {@code employerContributions} are
 * {@code null}-able solely to mirror the TS optional fields: TS
 * {@code computePayslip} always returns them, and {@code summarizePayslips}
 * treats absent values as 0 ({@code ?? 0}).</p>
 *
 * <p>Field order and names mirror the TS interface and align with
 * {@code PayslipResponse} in {@code com.workzenhr.modules.payroll.application}
 * (which additionally carries id/run/employee/payment fields owned by the
 * service layer, not the calculator).</p>
 */
public record PayslipComputation(
        int workingDays,
        BigDecimal paidDays,
        BigDecimal lopDays,
        BigDecimal basic,
        BigDecimal hra,
        BigDecimal allowances,
        BigDecimal variablePay,
        BigDecimal gross,
        BigDecimal pfEmployee,
        BigDecimal esiEmployee,
        BigDecimal tds,
        BigDecimal professionalTax,
        BigDecimal lwf,
        BigDecimal lwfEmployer,
        BigDecimal otherDeductions,
        BigDecimal totalDeductions,
        BigDecimal net,
        BigDecimal employerPf,
        BigDecimal employerEsi,
        BigDecimal pfWages,
        BigDecimal epsWages,
        BigDecimal esiWages,
        BigDecimal edli,
        BigDecimal gratuityProvision,
        BigDecimal statutoryBonus,
        BigDecimal employerContributions) {
}
