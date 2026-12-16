package com.workzenhr.modules.lifecycle.application;

import java.math.BigDecimal;

/**
 * Port of {@code ExitFnfPreview} in {@code ui/exit-types.ts} — the live
 * Full &amp; Final preview embedded in GET /lifecycle/exits/{id} (TS
 * {@code getExitDetail}); otherCredits/recoveries/statutoryDeductions are 0
 * in the preview. Computed from payroll salary structures, paid-leave
 * balances and asset assignments (cross-module reads, see ExitService).
 *
 * <p>V14 additive lines mirror {@link ExitSettlementDto}: notice pay /
 * gratuity / reimbursement / advances are explicit {@code ZERO} plus named
 * {@code unavailableReasons} entries in preview (no port supplies them);
 * {@code lopDays} comes from the attendance LOP port when configured and
 * its deduction is already inside {@code netPayable}.</p>
 */
public record ExitPreviewDto(
        BigDecimal salaryBase,
        BigDecimal earnedTillLwd,
        BigDecimal leaveEncashment,
        BigDecimal encashedDays,
        Integer unreturnedAssetCount,
        BigDecimal otherCredits,
        BigDecimal recoveries,
        BigDecimal statutoryDeductions,
        BigDecimal netPayable,
        BigDecimal noticePayAmount,
        BigDecimal gratuityAmount,
        BigDecimal lopDays,
        BigDecimal reimbursementTotal,
        BigDecimal advancesRecovered,
        String unavailableReasons) {

    /** Legacy arity (pre-V14). */
    public ExitPreviewDto(BigDecimal salaryBase, BigDecimal earnedTillLwd, BigDecimal leaveEncashment,
                          BigDecimal encashedDays, Integer unreturnedAssetCount, BigDecimal otherCredits,
                          BigDecimal recoveries, BigDecimal statutoryDeductions, BigDecimal netPayable) {
        this(salaryBase, earnedTillLwd, leaveEncashment, encashedDays, unreturnedAssetCount, otherCredits,
                recoveries, statutoryDeductions, netPayable, null, null, null, null, null, null);
    }
}
