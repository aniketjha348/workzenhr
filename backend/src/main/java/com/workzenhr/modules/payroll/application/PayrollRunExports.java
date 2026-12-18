package com.workzenhr.modules.payroll.application;

import com.workzenhr.modules.payroll.calculators.PayrollEngineShared;
import com.workzenhr.modules.payroll.calculators.StatutoryExportEcr;
import com.workzenhr.modules.payroll.calculators.StatutoryExportEsic;
import com.workzenhr.modules.payroll.calculators.StatutoryExportPt;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.platform.tenant.EmployeePayrollProfilePort;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Pure formatting/summary helpers extracted from {@link PayrollRunServiceImpl}
 * (mechanical file-size refactor; no behaviour change).
 *
 * <p>{@link #payslipCsv} preserves the previous default export byte-for-byte:
 * any format other than the statutory branches below (including null/blank and
 * unknown values) writes exactly this payslip CSV, unchanged.</p>
 *
 * <p>Statutory branches (Wiring W1) delegate row formatting to the pure
 * builders in {@code calculators} ({@link StatutoryExportEcr},
 * {@link StatutoryExportEsic}, {@link StatutoryExportPt}); this class only maps
 * persisted {@link Payslip} buckets plus employee identity (from
 * {@link EmployeePayrollProfilePort.EmployeePayrollProfile}) into builder rows
 * and applies the documented inclusion rules:</p>
 * <ul>
 *   <li><b>ECR</b> — skip payslips whose profile flags {@code pfExempt} (an
 *       exempt employee has no EPF membership to report). Every other payslip
 *       is emitted, even with zero PF wages, so a missing/blank UAN renders an
 *       empty identifier for the caller to fix upstream instead of silently
 *       dropping the row (the builder's documented contract).</li>
 *   <li><b>ESIC</b> — include only rows with {@code esiWages > 0} (employees not
 *       insured in the period have nothing to report on the MC/return sheet).</li>
 *   <li><b>PT</b> — include rows with {@code professionalTax > 0} or
 *       {@code gross > 0} in the period (the statement lists every paid
 *       employee and shows nil PT where the slab is zero).</li>
 * </ul>
 *
 * <p>PT state source: the profile {@code state} when present (non-blank),
 * otherwise the free-text {@code workLocation} string, otherwise empty — the
 * row is still emitted (see {@link #ptState}). {@link #bankAdvice} totals the
 * payslips still awaiting payment. All helpers are pure functions of their
 * inputs — no repository access and no transaction of their own.</p>
 */
final class PayrollRunExports {

    private static final String PAYMENT_PAID = "PAID";
    private static final String PAYMENT_HELD = "HELD";

    /**
     * EPS pension diversion rate: 8.33% of the EPS-capped wage. The engine
     * persists no EPS-contribution bucket and defines no EPS rate constant
     * (only {@code EDLI_RATE = 0.005} in {@code PayrollEngineShared}); the
     * diversion rate is the statutory EPS share, corroborated by
     * {@code StatutoryExportEcrTest}'s golden rows (8.33% of 15000 → 1250).
     */
    private static final BigDecimal EPS_RATE = new BigDecimal("0.0833");

    private PayrollRunExports() {
    }

    static BankAdviceSummaryResponse bankAdvice(List<Payslip> payslips) {
        BigDecimal total = BigDecimal.ZERO;
        int count = 0;
        List<String> skipped = new ArrayList<>();
        for (Payslip payslip : payslips) {
            // Paid and deliberately held rows (issue #106) are not part of the
            // payment instruction; both are reported as skipped.
            if (PAYMENT_PAID.equals(payslip.getPaymentStatus())
                    || PAYMENT_HELD.equals(payslip.getPaymentStatus())) {
                skipped.add(payslip.getEmployeeId());
                continue;
            }
            BigDecimal net = PayrollMapper.zeroIfNull(payslip.getNet());
            if (net.signum() <= 0) {
                skipped.add(payslip.getEmployeeId());
                continue;
            }
            total = total.add(net);
            count++;
        }
        // dryRun has no persisted side effect either way: the advice is a projection.
        return new BankAdviceSummaryResponse(total, count, skipped);
    }

    static String payslipCsv(List<Payslip> payslips) {
        StringBuilder csv = new StringBuilder(
                "employeeId,basic,hra,allowances,variablePay,gross,pf,esi,tds,professionalTax,"
                        + "lwf,otherDeductions,totalDeductions,net,paymentStatus\n");
        for (Payslip payslip : payslips) {
            csv.append(payslip.getEmployeeId()).append(',')
                    .append(payslip.getBasic()).append(',')
                    .append(payslip.getHra()).append(',')
                    .append(payslip.getAllowances()).append(',')
                    .append(payslip.getVariablePay()).append(',')
                    .append(payslip.getGross()).append(',')
                    .append(payslip.getPfEmployee()).append(',')
                    .append(payslip.getEsiEmployee()).append(',')
                    .append(payslip.getTds()).append(',')
                    .append(payslip.getProfessionalTax()).append(',')
                    .append(payslip.getLwf()).append(',')
                    .append(payslip.getOtherDeductions()).append(',')
                    .append(payslip.getTotalDeductions()).append(',')
                    .append(payslip.getNet()).append(',')
                    .append(payslip.getPaymentStatus()).append('\n');
        }
        return csv.toString();
    }

    /**
     * ECR text (builder default delimiter {@code #~#} — no config property
     * exists for the delimiter; see {@link StatutoryExportEcr#DEFAULT_DELIMITER}
     * for the format-uncertainty note). UAN falls back to PF number inside the
     * builder. EDLI wages pass {@code epsWages}: the engine computes EDLI on
     * the EPS-capped wage ({@code PayrollEngineCore}), and the payslip persists
     * only the EDLI amount, not EDLI wages. Ref code is empty.
     */
    static String ecr(List<Payslip> payslips, Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles) {
        List<StatutoryExportEcr.EcrRow> rows = new ArrayList<>();
        for (Payslip payslip : payslips) {
            EmployeePayrollProfilePort.EmployeePayrollProfile profile = profileOf(profiles, payslip);
            // Inclusion rule (ECR): pfExempt employees are not EPF members.
            if (profile != null && Boolean.TRUE.equals(profile.pfExempt())) {
                continue;
            }
            rows.add(new StatutoryExportEcr.EcrRow(
                    profile == null ? null : profile.uan(),
                    profile == null ? null : profile.pfNumber(),
                    profile == null ? null : profile.fullName(),
                    payslip.getGross(),
                    payslip.getPfWages(),
                    payslip.getEpsWages(),
                    payslip.getEpsWages(),
                    payslip.getPfEmployee(),
                    payslip.getEmployerPf(),
                    epsContribution(payslip),
                    payslip.getEdli(),
                    payslip.getPaidDays(),
                    payslip.getWorkingDays(),
                    ""));
        }
        return StatutoryExportEcr.build(rows);
    }

    /** ESIC MC/return CSV: only insured rows ({@code esiWages > 0}) are emitted. */
    static String esic(List<Payslip> payslips, Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles) {
        List<StatutoryExportEsic.EsicRow> rows = new ArrayList<>();
        for (Payslip payslip : payslips) {
            // Inclusion rule (ESIC): no ESI wages in the period, nothing to report.
            if (PayrollMapper.zeroIfNull(payslip.getEsiWages()).signum() <= 0) {
                continue;
            }
            EmployeePayrollProfilePort.EmployeePayrollProfile profile = profileOf(profiles, payslip);
            rows.add(new StatutoryExportEsic.EsicRow(
                    profile == null ? null : profile.esiNumber(),
                    profile == null ? null : profile.employeeCode(),
                    profile == null ? null : profile.fullName(),
                    payslip.getEsiWages(),
                    payslip.getEsiEmployee(),
                    payslip.getEmployerEsi()));
        }
        return StatutoryExportEsic.build(rows);
    }

    /** PT statement CSV for the run period: rows with PT > 0 or gross > 0. */
    static String pt(List<Payslip> payslips, Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles,
                     Integer periodMonth, Integer periodYear) {
        int month = periodMonth == null ? 0 : periodMonth;
        int year = periodYear == null ? 0 : periodYear;
        List<StatutoryExportPt.PtRow> rows = new ArrayList<>();
        for (Payslip payslip : payslips) {
            // Inclusion rule (PT): every paid employee is listed (nil PT shown).
            if (PayrollMapper.zeroIfNull(payslip.getProfessionalTax()).signum() <= 0
                    && PayrollMapper.zeroIfNull(payslip.getGross()).signum() <= 0) {
                continue;
            }
            EmployeePayrollProfilePort.EmployeePayrollProfile profile = profileOf(profiles, payslip);
            rows.add(new StatutoryExportPt.PtRow(
                    profile == null ? null : profile.employeeCode(),
                    profile == null ? null : profile.fullName(),
                    ptState(profile),
                    payslip.getGross(),
                    payslip.getProfessionalTax(),
                    month, year));
        }
        return StatutoryExportPt.build(rows);
    }

    /**
     * EPS contribution derived from the persisted payslip, mirroring
     * {@code PayrollEngineCore} exactly: there, {@code epsWages} is the PF wage
     * capped at the ceiling and {@code employerPf = round(pfWages × employerRate)}
     * with the comment "EPS share is a diversion of employer PF, not an
     * addition" — but no EPS bucket is persisted. The diversion is therefore
     * {@code round(epsWages × 8.33%)} using the engine's whole-rupee
     * {@link PayrollEngineShared#round} convention (e.g. epsWages 15000 →
     * ₹1,250, as pinned by {@code StatutoryExportEcrTest}), capped at the
     * persisted {@code employerPf} because a diversion can never exceed the
     * employer total it is diverted from. The ECR builder derives field 9
     * (employer net) as {@code employerPf − epsContribution}.
     */
    static BigDecimal epsContribution(Payslip payslip) {
        if (payslip == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal diversion = PayrollEngineShared.round(
                PayrollMapper.zeroIfNull(payslip.getEpsWages()).multiply(EPS_RATE));
        return diversion.min(PayrollMapper.zeroIfNull(payslip.getEmployerPf())).max(BigDecimal.ZERO);
    }

    /**
     * PT jurisdiction source: the employee-record {@code state} when present,
     * else the free-text {@code workLocation} string, else empty. The employee
     * record's state is the address state on file; workLocation is the fallback
     * the record offers when no state was captured. A missing profile or both
     * fields blank yields "" (the row is still emitted — grouping by empty
     * state is visible rather than silently dropping the employee).
     */
    static String ptState(EmployeePayrollProfilePort.EmployeePayrollProfile profile) {
        if (profile == null) {
            return "";
        }
        if (profile.state() != null && !profile.state().isBlank()) {
            return profile.state().trim();
        }
        if (profile.workLocation() != null && !profile.workLocation().isBlank()) {
            return profile.workLocation().trim();
        }
        return "";
    }

    private static EmployeePayrollProfilePort.EmployeePayrollProfile profileOf(
            Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles, Payslip payslip) {
        if (profiles == null || payslip == null || payslip.getEmployeeId() == null) {
            return null;
        }
        return profiles.get(payslip.getEmployeeId());
    }
}
