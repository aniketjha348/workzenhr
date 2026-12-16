package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.util.List;

/**
 * Contractor 26Q quarterly summary for one financial year (V30): per FY
 * quarter, the contractor TDS deducted on generated payslips whose
 * calendar period falls in that quarter vs the challan principal recorded
 * in the register for the same FY/quarter; {@code difference} =
 * deducted − deposited (positive = short deposit, the salary
 * {@code TdsReturnService} convention). Interest is summed separately and
 * never counted as deposited TDS. Quarters with no activity report zeros.
 * {@code unmatchedChallanAmount} (round-3 polish) is the challan principal
 * recorded in a quarter above the TDS deducted in that same quarter —
 * deposits with no matching deduction in-quarter — i.e.
 * {@code max(0, deposited − deducted)}; the FY total sums the per-quarter
 * values without netting across quarters. A WorkZenHR-shaped (NOT verified
 * FVU) quarterly text export now exists alongside this reconciliation
 * surface — see {@code Contractor26qExport}.
 */
public record ContractorTdsSummaryResponse(
        String fyLabel,
        List<QuarterSummary> quarters,
        BigDecimal totalTdsDeducted,
        BigDecimal totalChallanAmount,
        BigDecimal totalInterest,
        BigDecimal totalDifference,
        BigDecimal totalUnmatchedChallanAmount) {

    /** One FY quarter's reconciliation row (zeros when nothing was recorded). */
    public record QuarterSummary(
            int quarter,
            BigDecimal totalTdsDeducted,
            BigDecimal totalChallanAmount,
            BigDecimal totalInterest,
            BigDecimal difference,
            long challanCount,
            BigDecimal unmatchedChallanAmount) {
    }
}
