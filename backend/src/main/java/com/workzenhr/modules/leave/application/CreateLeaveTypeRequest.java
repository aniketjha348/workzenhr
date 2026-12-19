package com.workzenhr.modules.leave.application;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Port of TS {@code LeaveTypeCreateSchema} (validators/leave-type.schema.ts).
 * Optional fields may be null; the service applies TS defaults on create
 * (annualQuota 12, isPaid true, requiresApproval true, carryForward false,
 * accrualModel UPFRONT, accrualAmount 0, colorKey "emerald").
 */
public record CreateLeaveTypeRequest(
        @NotBlank @Size(min = 1, max = 60) String name,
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
        // V16 policy layer. eligibilityJson is validated/typed in the service
        // (invalid -> 400); absent = unrestricted.
        @Size(max = 4000) String eligibilityJson,
        @Pattern(regexp = "NONE|INCLUDE_WEEKENDS|INCLUDE_HOLIDAYS|INCLUDE_BOTH") String sandwichPolicy,
        @Min(0) @Max(366) Integer sandwichMaxDays,
        Boolean encashmentEligible,
        @DecimalMin("0") BigDecimal encashmentMinBalanceDays,
        @DecimalMin("0") BigDecimal encashmentMaxDays,
        @Min(0) @Max(120) Integer carryForwardExpiryMonths,
        Boolean allowNegativeBalance,
        Boolean futureAccrualAdjust,
        // V64: document-required-after-N-days rule (null = no rule).
        @Min(0) @Max(366) Integer documentRequiredAfterDays) {

    /** Pre-V16 12-field construction (existing callers/tests): V16 fields default. */
    public CreateLeaveTypeRequest(String name, String code, Integer annualQuota, Boolean isPaid,
                                  Boolean requiresApproval, Boolean carryForward, Integer carryForwardCap,
                                  String accrualModel, BigDecimal accrualAmount, BigDecimal accrualCeiling,
                                  String colorKey, String description) {
        this(name, code, annualQuota, isPaid, requiresApproval, carryForward, carryForwardCap,
                accrualModel, accrualAmount, accrualCeiling, colorKey, description,
                null, null, null, null, null, null, null, null, null, null);
    }
}
