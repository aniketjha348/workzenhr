package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure arrears (retro-pay) calculator — Java-first, no TS port: backdated
 * salary revisions and missed first months have no existing formula to
 * port, so this composes the existing engine instead of inventing new
 * arithmetic. Zoho model (gap report Y2): when a revision's effective-from
 * month precedes the payout month, the delta for every already-closed
 * period is auto-computed into the payout month; the closed payslips are
 * never rewritten. A new joinee who joined after the run was processed
 * gets the missed days since joining as arrears in the next run.
 *
 * <p><b>Reuse points (no duplicated statutory formulas):</b></p>
 * <ul>
 *   <li>Template evaluation: {@link SalaryComponents#componentLinesFromTemplate}
 *       — the same sequential evaluator (FIXED / %BASIC / %GROSS / %CTC /
 *       BALANCE_OF_CTC / FORMULA DSL) {@code PayrollRunServiceImpl.computeRun}
 *       uses for the live run.</li>
 *   <li>Revised payslip: {@link PayrollEngineCore#computePayslip} with an
 *       input built exactly as computeRun builds it
 *       ({@code ComputePayslipInput.of(...).withPfExempt(...).withPeriodMonth(...)
 *       .withTaxProfile(...).withYtd(...)} plus {@code withComponents(...)}
 *       in template mode), so PF/ESI/PT/LWF/TDS/gratuity/statutory-bonus
 *       behaviour — including February PT and the ESI threshold cliff —
 *       is inherited, not re-implemented.</li>
 *   <li>Employer cost: {@link PayrollEngineSummary#summarizePayslips}' cost
 *       formula, applied to each side and subtracted.</li>
 *   <li>Prorated per-component display amounts reuse the engine's one
 *       rounding rule ({@link PayrollEngineShared#round} of
 *       {@code fullMonth * paidDays/workingDays}, ratio clamped exactly as
 *       {@link PayrollEngineCore} clamps it) so component lines reconcile
 *       with the computations they sit beside.</li>
 * </ul>
 *
 * <p><b>Guard rails:</b> a revision effective after the period start yields
 * a zero, explicitly-skipped line (the same structure-selection rule
 * computeRun applies — a structure effective after period start does not
 * govern that month); an identical revised structure under identical
 * context yields all-zero deltas naturally (no special case, no clamping);
 * negative deltas (recovery) stay negative; inputs are never mutated
 * (records copy their lists, the engine is pure).</p>
 *
 * <p><b>Consumed by the service layer as:</b> {@code computeRun} builds,
 * per employee with a backdated revision, one {@link ArrearsPeriodInput}
 * per closed period (finalized payslip mapped 1:1 from the {@code Payslip}
 * entity to {@link PayslipComputation} — the fields already align — plus
 * its {@code calculation_snapshot} lines, the revised structure/template
 * and the past period's normalised config/YTD/tax context), receives an
 * {@link ArrearsResult}, and folds the signed deltas into the payout
 * month's payslip (earning lines from {@code payoutComponentDeltas()},
 * statutory deltas applied once) while persisting per-period detail rows
 * keyed to the source payslip so a recalculate cannot pay the same arrears
 * twice. The exact wiring, the persistence shape and the open product
 * decisions (notably arrears TDS treatment: past-period delta vs
 * payout-month same-month/spread withholding, which this calculator
 * deliberately does not choose — see {@link ArrearsResult}) are documented
 * at the integration site in the service layer's wave notes.</p>
 *
 * <p>Validation is fail-loud {@link IllegalArgumentException} (null
 * finalized/salary/config, day ranges outside {@code 0..workingDays},
 * joining date outside the missed month, component-mode recompute without
 * the finalized snapshot lines or an explicit baseline) mirroring the
 * service layer's loud-refusal style for broken payroll inputs.</p>
 */
public final class ArrearsCalculator {

    private ArrearsCalculator() {
    }

    // ------------------------------------------------------------------
    // Revision arrears
    // ------------------------------------------------------------------

    /**
     * Sums the per-period deltas of {@code input} into one result destined
     * for the payout month. Skipped periods (revision not yet effective)
     * contribute an explicit zero line and nothing to the totals.
     */
    public static ArrearsResult compute(ArrearsInput input) {
        require(input != null, "ArrearsInput must not be null.");
        List<ArrearsResult.PeriodLine> lines = new ArrayList<>(input.periods().size());
        for (ArrearsPeriodInput period : input.periods()) {
            lines.add(periodLine(period));
        }
        return new ArrearsResult(input.employeeId(), input.payoutYear(), input.payoutMonth(), lines,
                sum(lines, ArrearsResult.PeriodLine::deltaBasic),
                sum(lines, ArrearsResult.PeriodLine::deltaHra),
                sum(lines, ArrearsResult.PeriodLine::deltaAllowances),
                sum(lines, ArrearsResult.PeriodLine::deltaVariablePay),
                sum(lines, ArrearsResult.PeriodLine::deltaGross),
                sum(lines, ArrearsResult.PeriodLine::deltaPfEmployee),
                sum(lines, ArrearsResult.PeriodLine::deltaEsiEmployee),
                sum(lines, ArrearsResult.PeriodLine::deltaTds),
                sum(lines, ArrearsResult.PeriodLine::deltaProfessionalTax),
                sum(lines, ArrearsResult.PeriodLine::deltaLwf),
                sum(lines, ArrearsResult.PeriodLine::deltaOtherDeductions),
                sum(lines, ArrearsResult.PeriodLine::deltaTotalDeductions),
                sum(lines, ArrearsResult.PeriodLine::deltaNet),
                sum(lines, ArrearsResult.PeriodLine::deltaNetBeforeTds),
                sum(lines, ArrearsResult.PeriodLine::deltaEmployerPf),
                sum(lines, ArrearsResult.PeriodLine::deltaEmployerEsi),
                sum(lines, ArrearsResult.PeriodLine::deltaLwfEmployer),
                sum(lines, ArrearsResult.PeriodLine::deltaPfWages),
                sum(lines, ArrearsResult.PeriodLine::deltaEpsWages),
                sum(lines, ArrearsResult.PeriodLine::deltaEsiWages),
                sum(lines, ArrearsResult.PeriodLine::deltaEdli),
                sum(lines, ArrearsResult.PeriodLine::deltaGratuityProvision),
                sum(lines, ArrearsResult.PeriodLine::deltaStatutoryBonus),
                sum(lines, ArrearsResult.PeriodLine::deltaEmployerContributions),
                sum(lines, ArrearsResult.PeriodLine::deltaEmployerCost));
    }

    /** Single-period convenience over {@link #compute(ArrearsInput)} (no payout context). */
    public static ArrearsResult forPeriod(ArrearsPeriodInput period) {
        require(period != null, "ArrearsPeriodInput must not be null.");
        return compute(ArrearsInput.single(null, null, null, period));
    }

    private static ArrearsResult.PeriodLine periodLine(ArrearsPeriodInput period) {
        validatePeriod(period);
        PayslipComputation finalized = period.finalizedPayslip();
        LocalDate periodStart = LocalDate.of(period.periodYear(), period.periodMonth(), 1);
        boolean skipped = period.revisedEffectiveFrom() != null
                && period.revisedEffectiveFrom().isAfter(periodStart);

        PayslipComputation revised;
        List<PayrollComponentLine> revisedLines;
        BigDecimal newRatio;
        if (skipped) {
            // Not effective for this month (computeRun structure-selection
            // rule): zero delta by construction, no recompute attempted.
            revised = finalized;
            revisedLines = period.finalizedComponentLines();
            newRatio = ratioFor(finalized, period.workingDays());
        } else {
            revisedLines = resolveRevisedLines(period.revisedSalary(), period.revisedTemplateLines(),
                    period.revisedComponentLines(), period.revisedCtcMonthly(),
                    "Revised salary template for period " + period.periodYear() + "-" + period.periodMonth()
                            + " is invalid: ");
            BigDecimal baseline = resolveBaseline(period, revisedLines);
            revised = computeRevised(period.revisedSalary(), period.config(), period.workingDays(),
                    period.paidDays(), period.payableDays(), baseline, period.ytd(), period.periodMonth(),
                    period.pfExempt(), period.taxProfile(), revisedLines);
            newRatio = ratioFor(period.workingDays(), period.paidDays());
        }
        List<ArrearsResult.ComponentDelta> deltas = componentDeltas(finalized, revised,
                period.finalizedComponentLines(), revisedLines,
                ratioFor(finalized, period.workingDays()), newRatio, skipped);
        return line(period.periodYear(), period.periodMonth(), ArrearsResult.PeriodKind.REVISION,
                !skipped,
                skipped ? ArrearsResult.SkipReason.EFFECTIVE_AFTER_PERIOD_START : ArrearsResult.SkipReason.NONE,
                finalized, revised, deltas);
    }

    // ------------------------------------------------------------------
    // New-joinee arrears
    // ------------------------------------------------------------------

    /**
     * Missed-month arrears for an employee who joined after that month's
     * run was processed: the month is computed at {@code paidDays} (days
     * worked since joining) with {@code payableDays = paidDays} unless LOP
     * since joining is supplied, against a synthetic all-zero baseline (no
     * payslip exists for the month). The single returned period line
     * ({@link ArrearsResult.PeriodKind#NEW_JOINEE}) therefore carries the
     * full missed amount as its deltas.
     */
    public static ArrearsResult newJoineeArrears(NewJoineeArrearsInput input) {
        validateJoiner(input);
        List<PayrollComponentLine> revisedLines = resolveRevisedLines(input.salary(), input.templateLines(),
                input.evaluatedComponents(), input.ctcMonthly(),
                "New-joinee salary template is invalid: ");
        BigDecimal payable = input.payableDays() != null ? input.payableDays() : input.paidDays();
        PayslipComputation revised = computeRevised(input.salary(), input.config(), input.workingDays(),
                input.paidDays(), payable, input.otherDeductions(), input.ytd(), input.periodMonth(),
                input.pfExempt(), input.taxProfile(), revisedLines);
        PayslipComputation finalizedZero = zeroComputation(input.workingDays());
        List<ArrearsResult.ComponentDelta> deltas = componentDeltas(finalizedZero, revised,
                null, revisedLines, BigDecimal.ZERO, ratioFor(input.workingDays(), input.paidDays()), false);
        ArrearsResult.PeriodLine line = line(input.periodYear(), input.periodMonth(),
                ArrearsResult.PeriodKind.NEW_JOINEE, true, ArrearsResult.SkipReason.NONE,
                finalizedZero, revised, deltas);
        return new ArrearsResult(input.employeeId(), null, null, List.of(line),
                line.deltaBasic(), line.deltaHra(), line.deltaAllowances(), line.deltaVariablePay(),
                line.deltaGross(), line.deltaPfEmployee(), line.deltaEsiEmployee(), line.deltaTds(),
                line.deltaProfessionalTax(), line.deltaLwf(), line.deltaOtherDeductions(),
                line.deltaTotalDeductions(), line.deltaNet(), line.deltaNetBeforeTds(),
                line.deltaEmployerPf(), line.deltaEmployerEsi(), line.deltaLwfEmployer(),
                line.deltaPfWages(), line.deltaEpsWages(), line.deltaEsiWages(), line.deltaEdli(),
                line.deltaGratuityProvision(), line.deltaStatutoryBonus(),
                line.deltaEmployerContributions(), line.deltaEmployerCost());
    }

    // ------------------------------------------------------------------
    // Revised computation (mirrors computeRun's input construction)
    // ------------------------------------------------------------------

    private static PayslipComputation computeRevised(SalaryInput salary, PayrollRuleConfig config,
                                                     int workingDays, BigDecimal paidDays,
                                                     BigDecimal payableDays, BigDecimal otherDeductions,
                                                     YtdContext ytd, int periodMonth, Boolean pfExempt,
                                                     TaxProfileInput taxProfile,
                                                     List<PayrollComponentLine> componentLines) {
        ComputePayslipInput input = ComputePayslipInput.of(salary, config, workingDays, paidDays)
                .withPfExempt(pfExempt)
                .withPeriodMonth(periodMonth)
                .withTaxProfile(taxProfile)
                .withYtd(ytd)
                .withPayableDays(payableDays)
                .withOtherDeductions(otherDeductions)
                .withComponents(componentLines);
        return PayrollEngineCore.computePayslip(input);
    }

    /**
     * Template evaluation with computeRun's precedence: a non-empty
     * template-line list is evaluated; otherwise pre-evaluated lines (null
     * = legacy mode, empty = component mode with zero earnings).
     */
    private static List<PayrollComponentLine> resolveRevisedLines(
            SalaryInput salary, List<TemplateComponentLineLike> templateLines,
            List<PayrollComponentLine> evaluatedComponents, BigDecimal ctcMonthly, String errorPrefix) {
        if (templateLines != null && !templateLines.isEmpty()) {
            try {
                return SalaryComponents.componentLinesFromTemplate(templateLines, salary, ctcMonthly);
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException(errorPrefix + ex.getMessage(), ex);
            }
        }
        return evaluatedComponents;
    }

    /**
     * The past run's non-component other deductions, so they cancel in the
     * delta: explicit baseline wins; else derived from the finalized
     * snapshot ({@code finalized.otherDeductions} minus prorated old
     * component deductions, exactly the split the engine produced); else
     * legacy mode passes the finalized {@code otherDeductions} through.
     * Component-mode recompute without either source fails loudly rather
     * than guessing a split and double-counting deductions.
     */
    private static BigDecimal resolveBaseline(ArrearsPeriodInput period,
                                              List<PayrollComponentLine> revisedLines) {
        if (period.baselineOtherDeductions() != null) {
            return period.baselineOtherDeductions();
        }
        PayslipComputation finalized = period.finalizedPayslip();
        if (period.finalizedComponentLines() != null) {
            BigDecimal oldComponentDeductions = proratedComponentDeductions(
                    period.finalizedComponentLines(), ratioFor(finalized, period.workingDays()));
            return PayrollEngineShared.nonNeg(
                    PayrollEngineShared.orZero(finalized.otherDeductions()).subtract(oldComponentDeductions));
        }
        if (revisedLines != null) {
            throw new IllegalArgumentException("Component-mode arrears for period "
                    + period.periodYear() + "-" + period.periodMonth()
                    + " needs the finalized component lines (calculation snapshot) or an explicit "
                    + "baselineOtherDeductions; refusing to guess the deduction split.");
        }
        return PayrollEngineShared.orZero(finalized.otherDeductions());
    }

    // ------------------------------------------------------------------
    // Per-component old-vs-new detail
    // ------------------------------------------------------------------

    private static List<ArrearsResult.ComponentDelta> componentDeltas(
            PayslipComputation finalized, PayslipComputation revised,
            List<PayrollComponentLine> finalizedLines, List<PayrollComponentLine> revisedLines,
            BigDecimal finalizedRatio, BigDecimal revisedRatio, boolean forceZero) {
        if (finalizedLines == null && revisedLines == null) {
            // Legacy mode: the four buckets, already prorated by the engine.
            return List.of(
                    delta("BASIC", finalized.basic(), revised.basic()),
                    delta("HRA", finalized.hra(), revised.hra()),
                    delta("OTHER_ALLOWANCES", finalized.allowances(), revised.allowances()),
                    delta("VARIABLE_PAY", finalized.variablePay(), revised.variablePay()));
        }
        Map<String, Acc> byId = new LinkedHashMap<>();
        if (finalizedLines != null) {
            for (PayrollComponentLine l : finalizedLines) {
                if (l == null) {
                    continue;
                }
                Acc acc = byId.computeIfAbsent(mergeKey(l), k -> new Acc(l.key(), l.category()));
                acc.finalized = acc.finalized.add(prorate(l.amount(), finalizedRatio));
            }
        }
        if (revisedLines != null) {
            for (PayrollComponentLine l : revisedLines) {
                if (l == null) {
                    continue;
                }
                Acc acc = byId.computeIfAbsent(mergeKey(l), k -> new Acc(l.key(), l.category()));
                if ((acc.key == null || acc.key.isBlank()) && l.key() != null) {
                    acc.key = l.key();
                }
                acc.revised = acc.revised.add(prorate(l.amount(), revisedRatio));
            }
        }
        List<ArrearsResult.ComponentDelta> out = new ArrayList<>(byId.size());
        for (Acc acc : byId.values()) {
            BigDecimal oldAmt = acc.finalized;
            BigDecimal newAmt = forceZero ? acc.finalized : acc.revised;
            out.add(new ArrearsResult.ComponentDelta(acc.key, acc.category, oldAmt, newAmt,
                    newAmt.subtract(oldAmt)));
        }
        return List.copyOf(out);
    }

    private static ArrearsResult.ComponentDelta delta(String key, BigDecimal finalizedAmount,
                                                      BigDecimal revisedAmount) {
        BigDecimal oldAmt = PayrollEngineShared.orZero(finalizedAmount);
        BigDecimal newAmt = PayrollEngineShared.orZero(revisedAmount);
        return new ArrearsResult.ComponentDelta(key, "EARNING", oldAmt, newAmt, newAmt.subtract(oldAmt));
    }

    private static String mergeKey(PayrollComponentLine line) {
        String key = line.key() == null ? "" : line.key().trim().toUpperCase(Locale.ROOT);
        String category = line.category() == null ? "" : line.category();
        return key + "\u0000" + category;
    }

    /** Engine proration for one evaluated line: whole-rupee round of full x ratio. */
    private static BigDecimal prorate(BigDecimal fullMonthAmount, BigDecimal ratio) {
        return PayrollEngineShared.round(PayrollEngineShared.nonNeg(fullMonthAmount).multiply(ratio));
    }

    private static BigDecimal proratedComponentDeductions(List<PayrollComponentLine> lines, BigDecimal ratio) {
        BigDecimal sum = BigDecimal.ZERO;
        for (PayrollComponentLine l : lines) {
            if (l != null && "DEDUCTION".equals(l.category())) {
                sum = sum.add(prorate(l.amount(), ratio));
            }
        }
        return sum;
    }

    // ------------------------------------------------------------------
    // Period line assembly (all deltas are revised - finalized)
    // ------------------------------------------------------------------

    private static ArrearsResult.PeriodLine line(int periodYear, int periodMonth,
                                                 ArrearsResult.PeriodKind kind, boolean applied,
                                                 ArrearsResult.SkipReason skipReason,
                                                 PayslipComputation finalized, PayslipComputation revised,
                                                 List<ArrearsResult.ComponentDelta> componentDeltas) {
        BigDecimal dBasic = sub(revised.basic(), finalized.basic());
        BigDecimal dGross = sub(revised.gross(), finalized.gross());
        BigDecimal dPf = sub(revised.pfEmployee(), finalized.pfEmployee());
        BigDecimal dEsi = sub(revised.esiEmployee(), finalized.esiEmployee());
        BigDecimal dTds = sub(revised.tds(), finalized.tds());
        BigDecimal dPt = sub(revised.professionalTax(), finalized.professionalTax());
        BigDecimal dLwf = sub(revised.lwf(), finalized.lwf());
        BigDecimal dOther = sub(revised.otherDeductions(), finalized.otherDeductions());
        BigDecimal dTotal = sub(revised.totalDeductions(), finalized.totalDeductions());
        BigDecimal dNet = sub(revised.net(), finalized.net());
        BigDecimal dNetBeforeTds = dGross.subtract(dPf).subtract(dEsi).subtract(dPt)
                .subtract(dLwf).subtract(dOther);
        BigDecimal oldEmployerCost = PayrollEngineSummary.summarizePayslips(List.of(finalized)).employerCost();
        BigDecimal newEmployerCost = PayrollEngineSummary.summarizePayslips(List.of(revised)).employerCost();
        return new ArrearsResult.PeriodLine(periodYear, periodMonth, kind, applied, skipReason,
                finalized, revised, componentDeltas,
                dBasic,
                sub(revised.hra(), finalized.hra()),
                sub(revised.allowances(), finalized.allowances()),
                sub(revised.variablePay(), finalized.variablePay()),
                dGross, dPf, dEsi, dTds, dPt, dLwf, dOther, dTotal, dNet, dNetBeforeTds,
                sub(revised.employerPf(), finalized.employerPf()),
                sub(revised.employerEsi(), finalized.employerEsi()),
                sub(revised.lwfEmployer(), finalized.lwfEmployer()),
                sub(revised.pfWages(), finalized.pfWages()),
                sub(revised.epsWages(), finalized.epsWages()),
                sub(revised.esiWages(), finalized.esiWages()),
                sub(revised.edli(), finalized.edli()),
                sub(revised.gratuityProvision(), finalized.gratuityProvision()),
                sub(revised.statutoryBonus(), finalized.statutoryBonus()),
                sub(revised.employerContributions(), finalized.employerContributions()),
                newEmployerCost.subtract(oldEmployerCost));
    }

    private static BigDecimal sub(BigDecimal revised, BigDecimal finalized) {
        return PayrollEngineShared.orZero(revised).subtract(PayrollEngineShared.orZero(finalized));
    }

    private static BigDecimal sum(List<ArrearsResult.PeriodLine> lines,
                                  java.util.function.Function<ArrearsResult.PeriodLine, BigDecimal> field) {
        BigDecimal total = BigDecimal.ZERO;
        for (ArrearsResult.PeriodLine line : lines) {
            total = total.add(field.apply(line));
        }
        return total;
    }

    // ------------------------------------------------------------------
    // Ratios and baselines (engine clamping mirrored)
    // ------------------------------------------------------------------

    private static BigDecimal ratioFor(PayslipComputation computation, int fallbackWorkingDays) {
        int working = computation.workingDays() > 0 ? computation.workingDays() : fallbackWorkingDays;
        return ratioFor(working, computation.paidDays());
    }

    private static BigDecimal ratioFor(int workingDays, BigDecimal paidDays) {
        int safeWorking = workingDays > 0 ? workingDays : 1;
        BigDecimal workingBd = BigDecimal.valueOf(safeWorking);
        BigDecimal paidSafe = PayrollEngineShared.orZero(paidDays)
                .max(BigDecimal.ZERO).min(workingBd);
        return paidSafe.divide(workingBd, MathContext.DECIMAL128);
    }

    private static PayslipComputation zeroComputation(int workingDays) {
        BigDecimal z = BigDecimal.ZERO;
        return new PayslipComputation(workingDays, z, z, z, z, z, z, z, z, z, z, z, z, z, z, z, z,
                z, z, z, z, z, z, z, z, z);
    }

    // ------------------------------------------------------------------
    // Validation (fail loud, mirroring the service layer's refusals)
    // ------------------------------------------------------------------

    private static void validatePeriod(ArrearsPeriodInput period) {
        require(period != null, "ArrearsPeriodInput must not be null.");
        require(period.finalizedPayslip() != null,
                "Finalized payslip snapshot must not be null for period "
                        + period.periodYear() + "-" + period.periodMonth() + ".");
        require(period.revisedSalary() != null,
                "Revised salary must not be null for period "
                        + period.periodYear() + "-" + period.periodMonth() + ".");
        require(period.config() != null,
                "Rule config must not be null for period "
                        + period.periodYear() + "-" + period.periodMonth() + ".");
        require(period.workingDays() >= 1,
                "Working days must be >= 1 for period "
                        + period.periodYear() + "-" + period.periodMonth() + ".");
        requireDayRange(period.paidDays(), period.workingDays(), "paidDays", period.periodYear(), period.periodMonth());
        if (period.payableDays() != null) {
            requireDayRange(period.payableDays(), period.workingDays(), "payableDays",
                    period.periodYear(), period.periodMonth());
        }
    }

    private static void validateJoiner(NewJoineeArrearsInput input) {
        require(input != null, "NewJoineeArrearsInput must not be null.");
        require(input.salary() != null, "New-joinee salary must not be null.");
        require(input.config() != null, "New-joinee rule config must not be null.");
        require(input.joiningDate() != null, "New-joinee joining date must not be null.");
        require(input.workingDays() >= 1, "Working days must be >= 1 for the missed month.");
        LocalDate periodStart = LocalDate.of(input.periodYear(), input.periodMonth(), 1);
        LocalDate periodEnd = periodStart.withDayOfMonth(periodStart.lengthOfMonth());
        require(!input.joiningDate().isBefore(periodStart) && !input.joiningDate().isAfter(periodEnd),
                "Joining date " + input.joiningDate() + " is outside the missed period "
                        + input.periodYear() + "-" + input.periodMonth() + ".");
        requireDayRange(input.paidDays(), input.workingDays(), "paidDays",
                input.periodYear(), input.periodMonth());
        if (input.payableDays() != null) {
            requireDayRange(input.payableDays(), input.workingDays(), "payableDays",
                    input.periodYear(), input.periodMonth());
            require(input.payableDays().compareTo(input.paidDays()) >= 0,
                    "payableDays must be >= paidDays (payable window since joining cannot be "
                            + "smaller than the days actually worked).");
        }
    }

    private static void requireDayRange(BigDecimal days, int workingDays, String field,
                                        int periodYear, int periodMonth) {
        require(days != null, field + " must not be null for period " + periodYear + "-" + periodMonth + ".");
        require(days.signum() >= 0 && days.compareTo(BigDecimal.valueOf(workingDays)) <= 0,
                field + " must be between 0 and the working days (" + workingDays + ") for period "
                        + periodYear + "-" + periodMonth + " but was " + days + ".");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }

    /** Mutable merge accumulator for component deltas (duplicate key+category lines sum, as engine buckets do). */
    private static final class Acc {
        private String key;
        private final String category;
        private BigDecimal finalized = BigDecimal.ZERO;
        private BigDecimal revised = BigDecimal.ZERO;

        private Acc(String key, String category) {
            this.key = key;
            this.category = category;
        }
    }
}
