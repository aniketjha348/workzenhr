package com.workzenhr.modules.leave.application;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * V16 create-blackout payload. {@code leaveTypeId} null/blank = all types.
 * Date realism/order and reason presence are enforced in the service
 * (BusinessException, HTTP 400), consistent with leave validation style.
 */
public record CreateLeaveBlackoutRequest(
        @Size(max = 255) String leaveTypeId,
        @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}", message = "Expected YYYY-MM-DD") String dateFrom,
        @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}", message = "Expected YYYY-MM-DD") String dateTo,
        @Size(max = 300) String reason) {
}
