package com.workzenhr.modules.attendance.application;

import java.time.LocalDate;

/** Mirrors TS {@code AttendanceSummaryQuerySchema}: optional from/to range. */
public record AttendanceSummaryQuery(LocalDate from, LocalDate to) {
}
