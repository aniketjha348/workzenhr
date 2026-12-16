package com.workzenhr.modules.leave.application;

import jakarta.validation.constraints.Pattern;

/**
 * Port of TS {@code LeaveCalendarQuerySchema}. Default month = current
 * month in the tenant timezone (service impl).
 */
public record LeaveCalendarQuery(
        @Pattern(regexp = "\\d{4}-(0[1-9]|1[0-2])", message = "Expected YYYY-MM") String month) {
}
