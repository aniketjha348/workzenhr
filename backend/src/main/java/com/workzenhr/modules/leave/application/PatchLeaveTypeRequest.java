package com.workzenhr.modules.leave.application;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Port of TS {@code LeaveTypePatchSchema}: all fields optional, NO
 * defaults - the service applies only present fields. LIMITATION vs TS:
 * a record cannot distinguish "absent" from explicit JSON null, so
 * null-clearable fields (code, carryForwardCap, accrualCeiling,
 * description) cannot be told apart from omitted ones; the impl must
 * pick one convention (documented in leave.md Risks).
 */
public record PatchLeaveTypeRequest(
        @Size(min = 1, max = 60) String name,
        @Size(max = 8) String code,
        @Min(0) @Max(365) Integer annualQuota,
        Boolean isPaid,
        Boolean requiresApproval,
        Boolean carryForward,
        @Min(0) @Max(365) Integer carryForwardCap,
        @Pattern(regexp = "UPFRONT|MONTHLY|ANNIVERSARY") String accrualModel,
        @DecimalMin("0") BigDecimal accrualAmount,
        @DecimalMin("0") BigDecimal accrualCeiling,
        @Size(max = 30) String colorKey,
        @Size(max = 300) String description,
        // V16 policy layer (patch applies present fields only; blank
        // eligibilityJson clears the restriction).
        @Size(max = 4000) String eligibilityJson,
        @Pattern(regexp = "NONE|INCLUDE_WEEKENDS|INCLUDE_HOLIDAYS|INCLUDE_BOTH") String sandwichPolicy,
        @Min(0) @Max(366) Integer sandwichMaxDays,
        Boolean encashmentEligible,
        @DecimalMin("0") BigDecimal encashmentMinBalanceDays,
        @DecimalMin("0") BigDecimal encashmentMaxDays,
        @Min(0) @Max(120) Integer carryForwardExpiryMonths,
        Boolean allowNegativeBalance,
        Boolean futureAccrualAdjust,
        // V64: document-required-after-N-days rule.
        @Min(0) @Max(366) Integer documentRequiredAfterDays) {

    /** Pre-V16 12-field construction (existing callers/tests): V16 fields default. */
    public PatchLeaveTypeRequest(String name, String code, Integer annualQuota, Boolean isPaid,
                                 Boolean requiresApproval, Boolean carryForward, Integer carryForwardCap,
                                 String accrualModel, BigDecimal accrualAmount, BigDecimal accrualCeiling,
                                 String colorKey, String description) {
        this(name, code, annualQuota, isPaid, requiresApproval, carryForward, carryForwardCap,
                accrualModel, accrualAmount, accrualCeiling, colorKey, description,
                null, null, null, null, null, null, null, null, null, null);
    }
}
