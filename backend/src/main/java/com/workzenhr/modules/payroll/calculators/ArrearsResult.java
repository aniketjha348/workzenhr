package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Arrears outcome for one employee: per-period old-vs-new lines plus signed
 * totals suitable for carrying into a future payout-month run WITHOUT
 * touching the closed payslips. Every delta is {@code revised - finalized}
 * (recovery cases are therefore explicitly negative — nothing is clamped),
 * whole rupees, produced by subtracting two engine computations so PF/ESI/
 * PT/LWF/TDS/gratuity/bonus arithmetic is never re-derived here.
 *
 * <p><b>TDS decomposition (read before integrating):</b> {@code deltaTds}
 * is the <em>past-period recompute</em> impact — what TDS would have been
 * had the past month been paid at the revised salary, under that past
 * period's own YTD/tax-profile context. It is information, not an
 * instruction to withhold exactly that amount in the payout month.
 * {@code deltaNet} includes it ({@code deltaNet = deltaGross -
 * deltaTotalDeductions}); {@code deltaNetBeforeTds} excludes it so the
 * integrator can instead tax the arrears gross in the payout month
 * (same-month withholding through the payout run's annualisation, a spread
 * across remaining months, or past-period delta). The calculator
 * deliberately exposes both nets and does not choose — see
 * {@link ArrearsCalculator}.</p>
 *
 * <p>{@code deltaEmployerCost} delta reuses
 * {@link PayrollEngineSummary#summarizePayslips(List)}'s employer-cost
 * formula (gross + employer PF/ESI + EDLI + gratuity + statutory bonus +
 * employer LWF + employer contributions) on each side. Wage-base deltas
 * ({@code deltaPfWages}/{@code deltaEpsWages}/{@code deltaEsiWages}) are
 * carried so PF/ESI arrears filings can be attributed either to the past
 * period or the payout month by the service layer.</p>
 *
 * <p>Money fields are never null after construction (null becomes 0,
 * mirroring the engine's {@code ?? 0} handling of the nullable
 * {@code lwf}/{@code lwfEmployer}/{@code employerContributions}).</p>
 */
public record ArrearsResult(
        String employeeId,
        Integer payoutYear,
        Integer payoutMonth,
        List<PeriodLine> lines,
        BigDecimal deltaBasic,
        BigDecimal deltaHra,
        BigDecimal deltaAllowances,
        BigDecimal deltaVariablePay,
        BigDecimal deltaGross,
        BigDecimal deltaPfEmployee,
        BigDecimal deltaEsiEmployee,
        BigDecimal deltaTds,
        BigDecimal deltaProfessionalTax,
        BigDecimal deltaLwf,
        BigDecimal deltaOtherDeductions,
        BigDecimal deltaTotalDeductions,
        BigDecimal deltaNet,
        BigDecimal deltaNetBeforeTds,
        BigDecimal deltaEmployerPf,
        BigDecimal deltaEmployerEsi,
        BigDecimal deltaLwfEmployer,
        BigDecimal deltaPfWages,
        BigDecimal deltaEpsWages,
        BigDecimal deltaEsiWages,
        BigDecimal deltaEdli,
        BigDecimal deltaGratuityProvision,
        BigDecimal deltaStatutoryBonus,
        BigDecimal deltaEmployerContributions,
        BigDecimal deltaEmployerCost) {

    /** Why a period line carries no delta. */
    public enum SkipReason {
        NONE,
        EFFECTIVE_AFTER_PERIOD_START
    }

    /** Which arrears flavour produced a period line. */
    public enum PeriodKind {
        REVISION,
        NEW_JOINEE
    }

    /**
     * One component's prorated old-vs-new amounts for a period. Amounts are
     * the amounts that actually appeared on the payslip (full-month line
     * amount x paid/working ratio, whole-rupee rounded per line exactly as
     * {@link PayrollEngineEarnings} prorates), so summing the EARNING deltas
     * reconciles to {@code deltaGross} up to the engine's per-line rounding.
     * In legacy mode the four buckets appear as BASIC/HRA/OTHER_ALLOWANCES/
     * VARIABLE_PAY earning lines.
     */
    public record ComponentDelta(
            String key,
            String category,
            BigDecimal finalizedAmount,
            BigDecimal revisedAmount,
            BigDecimal deltaAmount) {

        public ComponentDelta {
            key = key == null ? "" : key;
            category = category == null ? "" : category;
            finalizedAmount = nz(finalizedAmount);
            revisedAmount = nz(revisedAmount);
            deltaAmount = nz(deltaAmount);
        }
    }

    /**
     * One past period's outcome. {@code finalizedPayslip} is the immutable
     * snapshot as supplied (never modified); {@code revisedPayslip} is the
     * same period recomputed at the revised structure — for a skipped
     * period it is the finalized payslip itself, so every delta is zero by
     * construction. Both computations are carried whole so the service
     * layer can persist an audit snapshot without re-deriving anything.
     */
    public record PeriodLine(
            int periodYear,
            int periodMonth,
            PeriodKind kind,
            boolean applied,
            SkipReason skipReason,
            PayslipComputation finalizedPayslip,
            PayslipComputation revisedPayslip,
            List<ComponentDelta> componentDeltas,
            BigDecimal deltaBasic,
            BigDecimal deltaHra,
            BigDecimal deltaAllowances,
            BigDecimal deltaVariablePay,
            BigDecimal deltaGross,
            BigDecimal deltaPfEmployee,
            BigDecimal deltaEsiEmployee,
            BigDecimal deltaTds,
            BigDecimal deltaProfessionalTax,
            BigDecimal deltaLwf,
            BigDecimal deltaOtherDeductions,
            BigDecimal deltaTotalDeductions,
            BigDecimal deltaNet,
            BigDecimal deltaNetBeforeTds,
            BigDecimal deltaEmployerPf,
            BigDecimal deltaEmployerEsi,
            BigDecimal deltaLwfEmployer,
            BigDecimal deltaPfWages,
            BigDecimal deltaEpsWages,
            BigDecimal deltaEsiWages,
            BigDecimal deltaEdli,
            BigDecimal deltaGratuityProvision,
            BigDecimal deltaStatutoryBonus,
            BigDecimal deltaEmployerContributions,
            BigDecimal deltaEmployerCost) {

        public PeriodLine {
            kind = kind == null ? PeriodKind.REVISION : kind;
            skipReason = skipReason == null ? SkipReason.NONE : skipReason;
            componentDeltas = componentDeltas == null ? List.of() : List.copyOf(componentDeltas);
            deltaBasic = nz(deltaBasic);
            deltaHra = nz(deltaHra);
            deltaAllowances = nz(deltaAllowances);
            deltaVariablePay = nz(deltaVariablePay);
            deltaGross = nz(deltaGross);
            deltaPfEmployee = nz(deltaPfEmployee);
            deltaEsiEmployee = nz(deltaEsiEmployee);
            deltaTds = nz(deltaTds);
            deltaProfessionalTax = nz(deltaProfessionalTax);
            deltaLwf = nz(deltaLwf);
            deltaOtherDeductions = nz(deltaOtherDeductions);
            deltaTotalDeductions = nz(deltaTotalDeductions);
            deltaNet = nz(deltaNet);
            deltaNetBeforeTds = nz(deltaNetBeforeTds);
            deltaEmployerPf = nz(deltaEmployerPf);
            deltaEmployerEsi = nz(deltaEmployerEsi);
            deltaLwfEmployer = nz(deltaLwfEmployer);
            deltaPfWages = nz(deltaPfWages);
            deltaEpsWages = nz(deltaEpsWages);
            deltaEsiWages = nz(deltaEsiWages);
            deltaEdli = nz(deltaEdli);
            deltaGratuityProvision = nz(deltaGratuityProvision);
            deltaStatutoryBonus = nz(deltaStatutoryBonus);
            deltaEmployerContributions = nz(deltaEmployerContributions);
            deltaEmployerCost = nz(deltaEmployerCost);
        }

        /** True when this period is a recovery (negative net delta). */
        public boolean isRecovery() {
            return deltaNet.signum() < 0;
        }
    }

    public ArrearsResult {
        lines = lines == null ? List.of() : List.copyOf(lines);
        deltaBasic = nz(deltaBasic);
        deltaHra = nz(deltaHra);
        deltaAllowances = nz(deltaAllowances);
        deltaVariablePay = nz(deltaVariablePay);
        deltaGross = nz(deltaGross);
        deltaPfEmployee = nz(deltaPfEmployee);
        deltaEsiEmployee = nz(deltaEsiEmployee);
        deltaTds = nz(deltaTds);
        deltaProfessionalTax = nz(deltaProfessionalTax);
        deltaLwf = nz(deltaLwf);
        deltaOtherDeductions = nz(deltaOtherDeductions);
        deltaTotalDeductions = nz(deltaTotalDeductions);
        deltaNet = nz(deltaNet);
        deltaNetBeforeTds = nz(deltaNetBeforeTds);
        deltaEmployerPf = nz(deltaEmployerPf);
        deltaEmployerEsi = nz(deltaEmployerEsi);
        deltaLwfEmployer = nz(deltaLwfEmployer);
        deltaPfWages = nz(deltaPfWages);
        deltaEpsWages = nz(deltaEpsWages);
        deltaEsiWages = nz(deltaEsiWages);
        deltaEdli = nz(deltaEdli);
        deltaGratuityProvision = nz(deltaGratuityProvision);
        deltaStatutoryBonus = nz(deltaStatutoryBonus);
        deltaEmployerContributions = nz(deltaEmployerContributions);
        deltaEmployerCost = nz(deltaEmployerCost);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    /** Zero result with no lines (e.g. an employee with no arrears periods). */
    public static ArrearsResult empty(String employeeId, Integer payoutYear, Integer payoutMonth) {
        BigDecimal z = BigDecimal.ZERO;
        return new ArrearsResult(employeeId, payoutYear, payoutMonth, List.of(),
                z, z, z, z, z, z, z, z, z, z, z, z, z, z, z, z, z, z, z, z, z, z, z, z, z);
    }

    /** True when any money is actually owed/recoverable (non-zero gross or net totals). */
    public boolean hasArrears() {
        return deltaGross.signum() != 0 || deltaNet.signum() != 0;
    }

    /** True when the totals are a recovery from the employee (negative net delta). */
    public boolean isRecovery() {
        return deltaNet.signum() < 0;
    }

    /**
     * Component deltas aggregated across all periods by (key, category) —
     * the shape a payout-month run turns into earning/deduction lines.
     * Zero-delta components are dropped; first-seen order is preserved.
     * Duplicate (key, category) lines within a period were already merged
     * by the calculator, mirroring the engine's bucket sums.
     */
    public List<ComponentDelta> payoutComponentDeltas() {
        Map<String, ComponentDelta> byKey = new LinkedHashMap<>();
        for (PeriodLine line : lines) {
            for (ComponentDelta d : line.componentDeltas()) {
                String id = d.key().trim().toUpperCase(Locale.ROOT) + "\u0000" + d.category();
                ComponentDelta prev = byKey.get(id);
                if (prev == null) {
                    byKey.put(id, d);
                } else {
                    byKey.put(id, new ComponentDelta(
                            d.key().isBlank() ? prev.key() : d.key(),
                            d.category(),
                            prev.finalizedAmount().add(d.finalizedAmount()),
                            prev.revisedAmount().add(d.revisedAmount()),
                            prev.deltaAmount().add(d.deltaAmount())));
                }
            }
        }
        return byKey.values().stream()
                .filter(d -> d.deltaAmount().signum() != 0)
                .toList();
    }
}
