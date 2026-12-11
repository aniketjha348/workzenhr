package com.workzenhr.modules.leave.application;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * V16 patch-blackout payload: only present (non-null) fields apply, matching
 * the leave-type patch convention. {@code leaveTypeId} blank clears the
 * type restriction (applies to all types) — an explicit blank is the only
 * way to clear it through this record-based patch.
 */
public record PatchLeaveBlackoutRequest(
        @Size(max = 255) String leaveTypeId,
        @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}", message = "Expected YYYY-MM-DD") String dateFrom,
        @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}", message = "Expected YYYY-MM-DD") String dateTo,
        @Size(max = 300) String reason) {
}
