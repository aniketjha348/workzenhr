package com.workzenhr.modules.attendance.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/** Partial policy patch: null fields keep the stored/default value. */
public record WfhPolicyUpdateRequest(
        Boolean enabled,
        @Min(1) @Max(90) Integer maxDaysPerRequest,
        @Min(1) @Max(31) Integer maxDaysPerMonth,
        @Min(0) @Max(60) Integer minNoticeDays,
        Boolean allowHalfDay,
        Boolean requireReason) {
}
