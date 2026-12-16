package com.workzenhr.modules.payroll.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.modules.payroll.calculators.ArrearsResult;
import com.workzenhr.modules.payroll.calculators.ComputePayslipInput;
import com.workzenhr.modules.payroll.calculators.PayrollComponentLine;
import com.workzenhr.modules.payroll.calculators.PayrollEngineCore;
import com.workzenhr.modules.payroll.calculators.PayrollProcessingConfig;
import com.workzenhr.modules.payroll.calculators.PayslipComputation;
import com.workzenhr.modules.payroll.calculators.SalaryInput;
import com.workzenhr.modules.payroll.domain.PayrollArrearsLine;
import com.workzenhr.modules.payroll.domain.PayrollRun;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Arrears adjustment and row-building mechanics for
 * {@link PayrollArrearsAssembler}: the Wave BM/T5 payout-month TDS transform,
 * the signed fold into a freshly computed payout payslip, the result merge
 * and the persistence row/statutory-JSON builders.
 *
 * <p><b>TDS mode from the published pack ({@code processing.arrearsTdsMode},
 * Wave BM/T5).</b> Default {@code PAST_PERIOD}: the payout payslip absorbs
 * {@code ArrearsResult.deltaNet} (past-period TDS recompute delta included)
 * -- byte-identical to Wave W4. {@code PAYOUT_MONTH}: the adjustment instead
 * uses {@code deltaNetBeforeTds} and taxes the arrears gross in the payout
 * month -- {@link PayrollArrearsAssembler#computeArrears} rebuilds the payout
 * payslip input via {@code prepareEmployee} (same package, same
 * salary/config/YTD/tax profile the facade prepared), re-runs it through
 * {@link PayrollEngineCore#computePayslip} with the (cumulative) arrears
 * gross added (legacy: {@code otherAllowances} bucket; template mode:
 * synthetic taxable {@code ARREARS} earning line), and returns an
 * {@link ArrearsResult} whose TDS/total/net totals are already the
 * payout-mode ones, so the facade's unchanged fold produces
 * {@code baseNet + deltaNetBeforeTds - payoutTdsDelta}. Identity (verified
 * against {@code ArrearsCalculator}): the engine computes
 * {@code net = gross - totalDeductions} with {@code totalDeductions}
 * including TDS, and {@code deltaNetBeforeTds = deltaGross - (every non-TDS
 * deduction delta)}, hence {@code deltaNet = deltaNetBeforeTds - deltaTds}
 * exactly. Per-period payout TDS is allocated sequentially (cumulative
 * arrears gross period by period; each line's allocation is the increment
 * of the clone's TDS), and persisted in the statutory JSON as additive
 * {@code arrearsTdsMode}/{@code payoutTdsDelta}/{@code pastPeriodTdsDelta}
 * keys (payout mode only; the JSON is an opaque pass-through string, so
 * additive keys are reader-safe). Approximation limits of the clone route:
 * the arrears gross is added uniformly to the other-allowances bucket / one
 * synthetic line (its past-period bucket composition -- basic/HRA shares
 * that drive the old-regime HRA exemption -- is not replayed; the engine's
 * per-line {@code isTaxable} flag is carried but never read, TDS comes from
 * the aggregate gross); a negative (recovery) arrears gross that exceeds
 * the other-allowances bucket / lands on a synthetic line is clamped by
 * the engine's per-bucket {@code nonNeg}, so the clone's TDS then
 * understates the refund; the full-month addition is scaled by
 * {@code workingDays/paidDays} so the clone's prorated gross rises by
 * exactly the arrears deltaGross (per-bucket whole-rupee rounding can
 * still move it by a rupee on fractional months); annualising the arrears
 * gross means it enters the payout month's annual estimate multiplied by
 * the remaining months (the engine's current-month annualisation), so
 * slab/rebate/surcharge boundaries are judged on that annualised figure,
 * exactly as a recurring raise of the same amount would be.</p>
 *
 * <p><b>Post-computation signed adjustment, no engine re-run.</b>
 * {@link #applyArrears} adds deltaGross to gross, each statutory delta to
 * its own field (PF/ESI/PT/LWF/TDS/other/total-deductions), the engine-bucket
 * deltas to basic/hra/allowances/variablePay, deltaNet to net, and
 * employer/wage-base deltas to their fields. Nothing is routed through
 * otherDeductions. The negative-net gate in the facade runs AFTER this
 * adjustment on the final net.</p>
 *
 * <p><b>Loan ordering.</b> Loan allocation budgets on the pre-arrears
 * preliminary net (the facade allocates loans before arrears), so a loan
 * installment never consumes arrears money and arrears never rescues an
 * installment the base payslip could not carry.</p>
 *
 * <p>Persistence order (owned by the facade, built here): per applied
 * period line, one row per non-zero component delta in calculator order,
 * then the single {@code __STATUTORY__} row when any component saved or a
 * statutory delta is non-zero; deferred sources are consumed only after
 * that statutory row saved.</p>
 */
class ArrearsAdjustmentSupport {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final PayrollRunComputeAssembler assembler;

    ArrearsAdjustmentSupport(PayrollRunComputeAssembler assembler) {
        this.assembler = assembler;
    }

    /** Payout-mode transform outcome: rewritten result + total payout TDS delta. */
    record PayoutTdsOutcome(ArrearsResult result, BigDecimal payoutTdsDelta) {
    }

    /**
     * Wave BM/T5 payout-month TDS transform. Rebuilds the payout input for
     * this employee exactly as the facade prepared it ({@code prepareEmployee}
     * is package-private in the same package; its YTD/template/profile reads
     * are idempotent here because the facade has not yet saved this payslip
     * and the loan fold only touches {@code otherDeductions}, which the TDS
     * engine never reads -- so the clone's base TDS equals the facade's).
     * Periods are taxed sequentially on the cumulative arrears gross: line
     * i's allocation is the increment of the clone TDS when lines 1..i are
     * added, so allocations sum to the total exactly. Each transformed line
     * keeps every field except: {@code deltaTds} = allocation,
     * {@code deltaTotalDeductions} = past total - past TDS delta + allocation,
     * {@code deltaNet} = {@code deltaNetBeforeTds} - allocation (the identity
     * in the class notes, with the payout allocation in place of the past
     * delta).
     */
    PayoutTdsOutcome payoutMonthTransform(String tenant, PayrollRun payoutRun,
                                          PayrollRunComputeAssembler.ComputeContext context,
                                          String employeeId, ArrearsResult merged) {
        var payoutStructure = ArrearsEnrollmentSupport.structureEffectiveAt(context.structures(), employeeId,
                java.time.LocalDate.of(payoutRun.getPeriodYear(), payoutRun.getPeriodMonth(), 1));
        if (assembler == null || payoutStructure == null) {
            throw PayrollMapper.invalid("Arrears TDS mode PAYOUT_MONTH cannot rebuild the payout-month "
                    + "payslip input for employee " + employeeId + "; refusing to guess the payout TDS.");
        }
        PayrollRunComputeAssembler.PreparedEmployee prepared =
                assembler.prepareEmployee(tenant, payoutRun, context, payoutStructure);
        if (prepared == null || prepared.input() == null) {
            throw PayrollMapper.invalid("Arrears TDS mode PAYOUT_MONTH cannot rebuild the payout-month "
                    + "payslip input for employee " + employeeId + "; refusing to guess the payout TDS.");
        }
        ComputePayslipInput baseInput = prepared.input();
        BigDecimal baseTds = PayrollMapper.zeroIfNull(
                PayrollEngineCore.computePayslip(baseInput).tds());
        BigDecimal previousTds = baseTds;
        BigDecimal cumulativeGross = BigDecimal.ZERO;
        List<ArrearsResult.PeriodLine> lines = new ArrayList<>(merged.lines().size());
        for (ArrearsResult.PeriodLine line : merged.lines()) {
            cumulativeGross = cumulativeGross.add(PayrollMapper.zeroIfNull(line.deltaGross()));
            BigDecimal allocation = BigDecimal.ZERO;
            if (line.applied()) {
                BigDecimal cumulativeTds = PayrollMapper.zeroIfNull(
                        PayrollEngineCore.computePayslip(withArrearsGross(baseInput, cumulativeGross)).tds());
                allocation = cumulativeTds.subtract(previousTds);
                previousTds = cumulativeTds;
            }
            lines.add(new ArrearsResult.PeriodLine(
                    line.periodYear(), line.periodMonth(), line.kind(), line.applied(), line.skipReason(),
                    line.finalizedPayslip(), line.revisedPayslip(), line.componentDeltas(),
                    line.deltaBasic(), line.deltaHra(), line.deltaAllowances(), line.deltaVariablePay(),
                    line.deltaGross(), line.deltaPfEmployee(), line.deltaEsiEmployee(),
                    allocation,
                    line.deltaProfessionalTax(), line.deltaLwf(), line.deltaOtherDeductions(),
                    PayrollMapper.zeroIfNull(line.deltaTotalDeductions())
                            .subtract(PayrollMapper.zeroIfNull(line.deltaTds())).add(allocation),
                    PayrollMapper.zeroIfNull(line.deltaNetBeforeTds()).subtract(allocation),
                    line.deltaNetBeforeTds(),
                    line.deltaEmployerPf(), line.deltaEmployerEsi(), line.deltaLwfEmployer(),
                    line.deltaPfWages(), line.deltaEpsWages(), line.deltaEsiWages(), line.deltaEdli(),
                    line.deltaGratuityProvision(), line.deltaStatutoryBonus(),
                    line.deltaEmployerContributions(), line.deltaEmployerCost()));
        }
        BigDecimal payoutTdsDelta = previousTds.subtract(baseTds);
        ArrearsResult result = new ArrearsResult(merged.employeeId(), merged.payoutYear(), merged.payoutMonth(),
                lines,
                merged.deltaBasic(), merged.deltaHra(), merged.deltaAllowances(), merged.deltaVariablePay(),
                merged.deltaGross(), merged.deltaPfEmployee(), merged.deltaEsiEmployee(),
                payoutTdsDelta,
                merged.deltaProfessionalTax(), merged.deltaLwf(), merged.deltaOtherDeductions(),
                PayrollMapper.zeroIfNull(merged.deltaTotalDeductions())
                        .subtract(PayrollMapper.zeroIfNull(merged.deltaTds())).add(payoutTdsDelta),
                PayrollMapper.zeroIfNull(merged.deltaNetBeforeTds()).subtract(payoutTdsDelta),
                merged.deltaNetBeforeTds(),
                merged.deltaEmployerPf(), merged.deltaEmployerEsi(), merged.deltaLwfEmployer(),
                merged.deltaPfWages(), merged.deltaEpsWages(), merged.deltaEsiWages(), merged.deltaEdli(),
                merged.deltaGratuityProvision(), merged.deltaStatutoryBonus(),
                merged.deltaEmployerContributions(), merged.deltaEmployerCost());
        return new PayoutTdsOutcome(result, payoutTdsDelta);
    }

    /**
     * Clone of the payout input whose prorated gross rises by exactly
     * {@code arrearsGrossDelta} (scaled to a full-month addition by
     * {@code workingDays/paidDays}, engine-clamped paid days): legacy mode
     * adds it to the {@code otherAllowances} bucket (taxable through gross;
     * the bucket composition of the past delta is not replayed -- see class
     * notes), template/component mode appends one synthetic taxable
     * {@code ARREARS} EARNING line (no wage flags, so PF/ESI/bonus bases of
     * the clone are untouched; only its TDS is read). Zero paid days means
     * no payout gross to annualise against -- the clone is the base input
     * and the delta is zero. A negative addition that underflows the
     * other-allowances bucket (or a synthetic line) is clamped to zero by
     * the engine's per-bucket {@code nonNeg} -- documented limit.
     */
    static ComputePayslipInput withArrearsGross(ComputePayslipInput baseInput,
                                                BigDecimal arrearsGrossDelta) {
        BigDecimal delta = PayrollMapper.zeroIfNull(arrearsGrossDelta);
        if (delta.signum() == 0 || baseInput == null) {
            return baseInput;
        }
        int workingDays = baseInput.workingDays() > 0 ? baseInput.workingDays() : 1;
        BigDecimal workingBd = BigDecimal.valueOf(workingDays);
        BigDecimal paidSafe = PayrollMapper.zeroIfNull(baseInput.paidDays())
                .max(BigDecimal.ZERO).min(workingBd);
        if (paidSafe.signum() <= 0) {
            return baseInput;
        }
        BigDecimal fullMonthDelta = delta.multiply(workingBd).divide(paidSafe, MathContext.DECIMAL128);
        if (baseInput.components() != null) {
            List<PayrollComponentLine> lines = new ArrayList<>(baseInput.components());
            lines.add(new PayrollComponentLine("ARREARS", "EARNING", fullMonthDelta, true, false, false, false));
            return baseInput.withComponents(lines);
        }
        SalaryInput salary = baseInput.salary() == null ? SalaryInput.zero() : baseInput.salary();
        SalaryInput modified = new SalaryInput(salary.basicMonthly(), salary.hraMonthly(),
                PayrollMapper.zeroIfNull(salary.otherAllowancesMonthly()).add(fullMonthDelta),
                salary.variablePayMonthly());
        return new ComputePayslipInput(modified, baseInput.config(), baseInput.workingDays(),
                baseInput.paidDays(), baseInput.payableDays(), baseInput.otherDeductions(), baseInput.ytd(),
                baseInput.periodMonth(), baseInput.pfExempt(), null, baseInput.taxProfile());
    }

    /**
     * Folds signed arrears deltas into a freshly computed payout payslip:
     * deltaGross to gross, statutory deltas to their own fields, bucket
     * deltas to basic/hra/allowances/variablePay, deltaNet to net, employer
     * and wage-base deltas to theirs. Zero deltas are a no-op by addition.
     * Mode-agnostic by construction: in {@code PAYOUT_MONTH} mode the
     * caller has already rewritten the result's
     * deltaTds/deltaTotalDeductions/deltaNet to the payout-month figures
     * ({@code deltaNet = deltaNetBeforeTds - payoutTdsDelta}), so this same
     * fold yields {@code baseNet + deltaNetBeforeTds - payoutTdsDelta};
     * in {@code PAST_PERIOD} mode the result is the calculator's untouched
     * output and the fold is the Wave W4 behaviour verbatim.
     */
    PayslipComputation applyArrears(PayslipComputation base, ArrearsResult arrears) {
        if (base == null || arrears == null) {
            return base;
        }
        return new PayslipComputation(
                base.workingDays(), base.paidDays(), base.lopDays(),
                add(base.basic(), arrears.deltaBasic()),
                add(base.hra(), arrears.deltaHra()),
                add(base.allowances(), arrears.deltaAllowances()),
                add(base.variablePay(), arrears.deltaVariablePay()),
                add(base.gross(), arrears.deltaGross()),
                add(base.pfEmployee(), arrears.deltaPfEmployee()),
                add(base.esiEmployee(), arrears.deltaEsiEmployee()),
                add(base.tds(), arrears.deltaTds()),
                add(base.professionalTax(), arrears.deltaProfessionalTax()),
                add(base.lwf(), arrears.deltaLwf()),
                add(base.lwfEmployer(), arrears.deltaLwfEmployer()),
                add(base.otherDeductions(), arrears.deltaOtherDeductions()),
                add(base.totalDeductions(), arrears.deltaTotalDeductions()),
                add(base.net(), arrears.deltaNet()),
                add(base.employerPf(), arrears.deltaEmployerPf()),
                add(base.employerEsi(), arrears.deltaEmployerEsi()),
                add(base.pfWages(), arrears.deltaPfWages()),
                add(base.epsWages(), arrears.deltaEpsWages()),
                add(base.esiWages(), arrears.deltaEsiWages()),
                add(base.edli(), arrears.deltaEdli()),
                add(base.gratuityProvision(), arrears.deltaGratuityProvision()),
                add(base.statutoryBonus(), arrears.deltaStatutoryBonus()),
                add(base.employerContributions(), arrears.deltaEmployerContributions()));
    }

    static PayrollArrearsLine baseRow(String tenant, String payoutRunId, String employeeId,
                                      PayrollArrearsAssembler.SourceRef ref,
                                      ArrearsResult.PeriodLine line,
                                      String componentKey, String category) {
        PayrollArrearsLine row = new PayrollArrearsLine();
        row.setTenantId(tenant);
        row.setEmployeeId(employeeId);
        row.setPayoutRunId(payoutRunId);
        row.setSourcePayslipId(ref == null ? null : ref.sourcePayslipId());
        row.setRevisedStructureId(ref == null ? null : ref.revisedStructureId());
        row.setPeriodYear(line.periodYear());
        row.setPeriodMonth(line.periodMonth());
        row.setKind(line.kind() == null ? "REVISION" : line.kind().name());
        row.setComponentKey(componentKey);
        row.setCategory(category);
        row.setCreatedAt(java.time.LocalDateTime.now());
        return row;
    }

    static boolean hasStatutoryDelta(ArrearsResult.PeriodLine line) {
        return nonZero(line.deltaPfEmployee()) || nonZero(line.deltaEsiEmployee())
                || nonZero(line.deltaTds()) || nonZero(line.deltaProfessionalTax())
                || nonZero(line.deltaLwf()) || nonZero(line.deltaOtherDeductions())
                || nonZero(line.deltaTotalDeductions()) || nonZero(line.deltaEmployerPf())
                || nonZero(line.deltaEmployerEsi()) || nonZero(line.deltaLwfEmployer())
                || nonZero(line.deltaPfWages()) || nonZero(line.deltaEpsWages())
                || nonZero(line.deltaEsiWages()) || nonZero(line.deltaEdli())
                || nonZero(line.deltaGratuityProvision()) || nonZero(line.deltaStatutoryBonus())
                || nonZero(line.deltaEmployerContributions());
    }

    static boolean nonZero(BigDecimal value) {
        return value != null && value.signum() != 0;
    }

    /**
     * Every statutory/employer delta of the period (incl. deltaNetBeforeTds).
     * In {@code PAYOUT_MONTH} mode three additive keys are appended --
     * {@code arrearsTdsMode}, {@code payoutTdsDelta} (this period's sequential
     * payout allocation, i.e. the line's applied deltaTds) and
     * {@code pastPeriodTdsDelta} (recovered from the line's own finalized/
     * revised payslip TDS difference, which the transform leaves intact) --
     * so the payout-mode audit trail keeps both TDS figures. The JSON is
     * stored and returned verbatim (no parser reads it back), and past-mode
     * output is byte-identical to Wave W4.
     */
    static String statutoryJson(ArrearsResult.PeriodLine line,
                                PayrollArrearsAssembler.ComputedArrears computed) {
        Map<String, Object> deltas = new LinkedHashMap<>();
        deltas.put("deltaGross", PayrollMapper.zeroIfNull(line.deltaGross()));
        deltas.put("deltaPfEmployee", PayrollMapper.zeroIfNull(line.deltaPfEmployee()));
        deltas.put("deltaEsiEmployee", PayrollMapper.zeroIfNull(line.deltaEsiEmployee()));
        deltas.put("deltaTds", PayrollMapper.zeroIfNull(line.deltaTds()));
        deltas.put("deltaProfessionalTax", PayrollMapper.zeroIfNull(line.deltaProfessionalTax()));
        deltas.put("deltaLwf", PayrollMapper.zeroIfNull(line.deltaLwf()));
        deltas.put("deltaOtherDeductions", PayrollMapper.zeroIfNull(line.deltaOtherDeductions()));
        deltas.put("deltaTotalDeductions", PayrollMapper.zeroIfNull(line.deltaTotalDeductions()));
        deltas.put("deltaNet", PayrollMapper.zeroIfNull(line.deltaNet()));
        deltas.put("deltaNetBeforeTds", PayrollMapper.zeroIfNull(line.deltaNetBeforeTds()));
        deltas.put("deltaBasic", PayrollMapper.zeroIfNull(line.deltaBasic()));
        deltas.put("deltaHra", PayrollMapper.zeroIfNull(line.deltaHra()));
        deltas.put("deltaAllowances", PayrollMapper.zeroIfNull(line.deltaAllowances()));
        deltas.put("deltaVariablePay", PayrollMapper.zeroIfNull(line.deltaVariablePay()));
        deltas.put("deltaEmployerPf", PayrollMapper.zeroIfNull(line.deltaEmployerPf()));
        deltas.put("deltaEmployerEsi", PayrollMapper.zeroIfNull(line.deltaEmployerEsi()));
        deltas.put("deltaLwfEmployer", PayrollMapper.zeroIfNull(line.deltaLwfEmployer()));
        deltas.put("deltaPfWages", PayrollMapper.zeroIfNull(line.deltaPfWages()));
        deltas.put("deltaEpsWages", PayrollMapper.zeroIfNull(line.deltaEpsWages()));
        deltas.put("deltaEsiWages", PayrollMapper.zeroIfNull(line.deltaEsiWages()));
        deltas.put("deltaEdli", PayrollMapper.zeroIfNull(line.deltaEdli()));
        deltas.put("deltaGratuityProvision", PayrollMapper.zeroIfNull(line.deltaGratuityProvision()));
        deltas.put("deltaStatutoryBonus", PayrollMapper.zeroIfNull(line.deltaStatutoryBonus()));
        deltas.put("deltaEmployerContributions", PayrollMapper.zeroIfNull(line.deltaEmployerContributions()));
        deltas.put("deltaEmployerCost", PayrollMapper.zeroIfNull(line.deltaEmployerCost()));
        if (computed != null && PayrollProcessingConfig.ARREARS_TDS_PAYOUT_MONTH.equals(computed.arrearsTdsMode())) {
            deltas.put("arrearsTdsMode", PayrollProcessingConfig.ARREARS_TDS_PAYOUT_MONTH);
            deltas.put("payoutTdsDelta", PayrollMapper.zeroIfNull(line.deltaTds()));
            BigDecimal pastTdsDelta = line.revisedPayslip() == null || line.finalizedPayslip() == null
                    ? BigDecimal.ZERO
                    : PayrollMapper.zeroIfNull(line.revisedPayslip().tds())
                            .subtract(PayrollMapper.zeroIfNull(line.finalizedPayslip().tds()));
            deltas.put("pastPeriodTdsDelta", pastTdsDelta);
        }
        try {
            return MAPPER.writeValueAsString(deltas);
        } catch (Exception ex) {
            throw PayrollMapper.invalid("Could not serialise the arrears statutory deltas.");
        }
    }

    static ArrearsResult merge(ArrearsResult a, ArrearsResult b) {
        List<ArrearsResult.PeriodLine> lines = new ArrayList<>(a.lines());
        lines.addAll(b.lines());
        return new ArrearsResult(a.employeeId(), a.payoutYear(), a.payoutMonth(), lines,
                add(a.deltaBasic(), b.deltaBasic()),
                add(a.deltaHra(), b.deltaHra()),
                add(a.deltaAllowances(), b.deltaAllowances()),
                add(a.deltaVariablePay(), b.deltaVariablePay()),
                add(a.deltaGross(), b.deltaGross()),
                add(a.deltaPfEmployee(), b.deltaPfEmployee()),
                add(a.deltaEsiEmployee(), b.deltaEsiEmployee()),
                add(a.deltaTds(), b.deltaTds()),
                add(a.deltaProfessionalTax(), b.deltaProfessionalTax()),
                add(a.deltaLwf(), b.deltaLwf()),
                add(a.deltaOtherDeductions(), b.deltaOtherDeductions()),
                add(a.deltaTotalDeductions(), b.deltaTotalDeductions()),
                add(a.deltaNet(), b.deltaNet()),
                add(a.deltaNetBeforeTds(), b.deltaNetBeforeTds()),
                add(a.deltaEmployerPf(), b.deltaEmployerPf()),
                add(a.deltaEmployerEsi(), b.deltaEmployerEsi()),
                add(a.deltaLwfEmployer(), b.deltaLwfEmployer()),
                add(a.deltaPfWages(), b.deltaPfWages()),
                add(a.deltaEpsWages(), b.deltaEpsWages()),
                add(a.deltaEsiWages(), b.deltaEsiWages()),
                add(a.deltaEdli(), b.deltaEdli()),
                add(a.deltaGratuityProvision(), b.deltaGratuityProvision()),
                add(a.deltaStatutoryBonus(), b.deltaStatutoryBonus()),
                add(a.deltaEmployerContributions(), b.deltaEmployerContributions()),
                add(a.deltaEmployerCost(), b.deltaEmployerCost()));
    }

    static boolean isFinalized(String status) {
        return "PAID".equals(status) || "LOCKED".equals(status);
    }

    /** Wave R1: null runType (legacy rows/fixtures) reads as REGULAR. */
    static String runTypeOf(PayrollRun run) {
        String type = run == null ? null : run.getRunType();
        return type == null || type.isBlank() ? "REGULAR" : type.trim().toUpperCase(java.util.Locale.ROOT);
    }

    static boolean isBefore(int yearA, int monthA, int yearB, int monthB) {
        return yearA != yearB ? yearA < yearB : monthA < monthB;
    }

    static BigDecimal add(BigDecimal value, BigDecimal delta) {
        return PayrollMapper.zeroIfNull(value).add(PayrollMapper.zeroIfNull(delta));
    }

    static String periodKey(int year, int month) {
        return year + "-" + month;
    }

    static String periodKey(int year, int month, String kind) {
        return year + "-" + month + "-" + kind;
    }
}
