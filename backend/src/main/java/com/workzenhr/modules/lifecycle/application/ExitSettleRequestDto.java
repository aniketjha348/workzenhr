package com.workzenhr.modules.lifecycle.application;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * Port of {@code ExitSettleSchema} in {@code validators/exit.schema.ts}.
 * Manual Full &amp; Final adjustments supplied by HR at settlement time; the
 * computed base (earned till LWD + leave encashment) is derived server-side
 * (see ExitService.previewSettlement).
 *
 * <p>V14: HR may also supply the lines no port can compute honestly —
 * {@code noticePayAmount}, {@code gratuityAmount}, {@code reimbursementTotal},
 * {@code advancesRecovered}. A line left null is stored as explicit ZERO with
 * an {@code unavailableReasons} entry on the settlement; a supplied line is
 * included in net payable and carries no unavailable entry.</p>
 */
public record ExitSettleRequestDto(
        @DecimalMin("0") BigDecimal otherCredits,
        @DecimalMin("0") BigDecimal recoveries,
        @DecimalMin("0") BigDecimal statutoryDeductions,
        @Size(max = 1000) String notes,
        @DecimalMin("0") BigDecimal noticePayAmount,
        @DecimalMin("0") BigDecimal gratuityAmount,
        @DecimalMin("0") BigDecimal reimbursementTotal,
        @DecimalMin("0") BigDecimal advancesRecovered) {

    /** Legacy arity (pre-V14). */
    public ExitSettleRequestDto(BigDecimal otherCredits, BigDecimal recoveries,
                                BigDecimal statutoryDeductions, String notes) {
        this(otherCredits, recoveries, statutoryDeductions, notes, null, null, null, null);
    }
}
