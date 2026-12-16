package com.workzenhr.modules.lifecycle.application;

import java.math.BigDecimal;

/**
 * Port of {@code ExitSettlement} in {@code D:\hrms\src\modules\lifecycle\types.ts}.
 * Stored JSON-stringified in ExitRecord.settlement by the TS settle flow.
 * Monetary amounts use BigDecimal (INR); encashedDays may be fractional.
 *
 * <p>V14 additive lines: {@code noticePayAmount}, {@code gratuityAmount},
 * {@code lopDays}, {@code reimbursementTotal}, {@code advancesRecovered}.
 * A line the service cannot honestly compute is an explicit {@code ZERO}
 * (when the settle/preview path ran with a salary base) plus a named entry
 * in {@code unavailableReasons} ({@code "field: reason"} entries joined by
 * {@code "; "}) — never a fabricated number. HR may supply notice pay /
 * gratuity / reimbursement / advances manually at settle time
 * ({@code ExitSettleRequestDto}); a supplied line has no unavailable entry.
 * {@code lopDays} is computed from the attendance LOP port when configured;
 * its amount ({@code lopDays × salaryBase ÷ days-in-LWD-month}) is already
 * reflected in {@code netPayable}. Rows settled before V14 parse with the
 * new lines {@code null} (unknown, not zero).</p>
 */
public record ExitSettlementDto(
        BigDecimal earnedTillLwd,
        BigDecimal leaveEncashment,
        BigDecimal encashedDays,
        BigDecimal otherCredits,
        BigDecimal recoveries,
        BigDecimal statutoryDeductions,
        BigDecimal netPayable,
        String currency,
        BigDecimal noticePayAmount,
        BigDecimal gratuityAmount,
        BigDecimal lopDays,
        BigDecimal reimbursementTotal,
        BigDecimal advancesRecovered,
        String unavailableReasons) {

    /** Legacy arity (pre-V14): new lines unknown (null). */
    public ExitSettlementDto(BigDecimal earnedTillLwd, BigDecimal leaveEncashment, BigDecimal encashedDays,
                             BigDecimal otherCredits, BigDecimal recoveries, BigDecimal statutoryDeductions,
                             BigDecimal netPayable, String currency) {
        this(earnedTillLwd, leaveEncashment, encashedDays, otherCredits, recoveries, statutoryDeductions,
                netPayable, currency, null, null, null, null, null, null);
    }
}
