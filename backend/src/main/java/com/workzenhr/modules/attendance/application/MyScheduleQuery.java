package com.workzenhr.modules.attendance.application;

import java.time.LocalDate;

/**
 * Window for the employee's own shift schedule. Both bounds are optional:
 * {@code from} defaults to the tenant-local today and {@code to} to 14 days
 * from {@code from} (inclusive window of 14 days).
 */
public record MyScheduleQuery(LocalDate from, LocalDate to) {
}
