package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * Port of {@code payroll-engine-summary.ts}: run totals and the
 * working-days calendar.
 *
 * <p><b>Rounding:</b> {@code summarizePayslips} applies whole-rupee
 * {@link PayrollEngineShared#round(BigDecimal)} to each total (TS {@code round});
 * sums are of the payslips' already-rounded fields, so the round is a no-op for
 * {@code computePayslip} output and only matters for hand-built fixtures.</p>
 */
public final class PayrollEngineSummary {

    /** TS {@code summarizePayslips} return shape. */
    public record PayslipSummary(
            long employeeCount,
            BigDecimal totalGross,
            BigDecimal totalDeductions,
            BigDecimal totalTds,
            BigDecimal totalNet,
            BigDecimal employerCost) {
    }

    private PayrollEngineSummary() {
    }

    /**
     * TS {@code summarizePayslips(payslips)}. Employer cost =
     * Σ(gross + employerPf + employerEsi + edli + gratuityProvision +
     * statutoryBonus + lwfEmployer + employerContributions), with absent
     * {@code lwfEmployer}/{@code employerContributions} counting as 0 (TS
     * {@code ?? 0}). A {@code null} list is treated as empty (TS would throw);
     * null money fields on a payslip count as 0 (defensive; TS fixtures always
     * set them). Null list elements are skipped.
     */
    public static PayslipSummary summarizePayslips(List<PayslipComputation> payslips) {
        BigDecimal totalGross = BigDecimal.ZERO;
        BigDecimal totalDeductions = BigDecimal.ZERO;
        BigDecimal totalTds = BigDecimal.ZERO;
        BigDecimal totalNet = BigDecimal.ZERO;
        BigDecimal employerCost = BigDecimal.ZERO;
        long count = 0;
        if (payslips != null) {
            for (PayslipComputation p : payslips) {
                if (p == null) {
                    continue;
                }
                count++;
                totalGross = totalGross.add(PayrollEngineShared.orZero(p.gross()));
                totalDeductions = totalDeductions.add(PayrollEngineShared.orZero(p.totalDeductions()));
                totalTds = totalTds.add(PayrollEngineShared.orZero(p.tds()));
                totalNet = totalNet.add(PayrollEngineShared.orZero(p.net()));
                employerCost = employerCost
                        .add(PayrollEngineShared.orZero(p.gross()))
                        .add(PayrollEngineShared.orZero(p.employerPf()))
                        .add(PayrollEngineShared.orZero(p.employerEsi()))
                        .add(PayrollEngineShared.orZero(p.edli()))
                        .add(PayrollEngineShared.orZero(p.gratuityProvision()))
                        .add(PayrollEngineShared.orZero(p.statutoryBonus()))
                        .add(PayrollEngineShared.orZero(p.lwfEmployer()))
                        .add(PayrollEngineShared.orZero(p.employerContributions()));
            }
        }
        return new PayslipSummary(
                count,
                PayrollEngineShared.round(totalGross),
                PayrollEngineShared.round(totalDeductions),
                PayrollEngineShared.round(totalTds),
                PayrollEngineShared.round(totalNet),
                PayrollEngineShared.round(employerCost));
    }

    /**
     * TS {@code workingDaysForMonth(year, month, holidays, weeklyOffDays = [0])}:
     * days in month minus weekly-off weekdays (0=Sunday … 6=Saturday, as in TS /
     * JS {@code Date.getDay()}) minus tenant holidays. {@code holidays} here is a
     * list of ISO {@code "yyyy-MM-dd"} strings (TS objects {@code { date }}); a
     * holiday falling on a weekly-off day is not double-subtracted.
     */
    public static int workingDaysForMonth(int year, int month, List<String> holidays,
                                          List<Integer> weeklyOffDays) {
        Set<String> holidaySet = holidays == null ? Set.of() : Set.copyOf(holidays);
        Set<Integer> weeklyOff = weeklyOffDays == null ? Set.of(0) : Set.copyOf(weeklyOffDays);
        LocalDate first = LocalDate.of(year, month, 1);
        int daysInMonth = first.lengthOfMonth();
        int working = 0;
        for (int day = 1; day <= daysInMonth; day++) {
            LocalDate date = LocalDate.of(year, month, day);
            // JS getDay(): Sunday=0 … Saturday=6. Java DayOfWeek: Monday=1 … Sunday=7.
            int dow = date.getDayOfWeek().getValue() % 7;
            String dateStr = String.format("%04d-%02d-%02d", year, month, day);
            if (!weeklyOff.contains(dow) && !holidaySet.contains(dateStr)) {
                working++;
            }
        }
        return working;
    }

    /** Default weekly-off = Sundays ({@code [0]}), as in TS. */
    public static int workingDaysForMonth(int year, int month, List<String> holidays) {
        return workingDaysForMonth(year, month, holidays, List.of(0));
    }
}
