package com.workzenhr.modules.attendance.application;

/** Mirrors TS {@code AttendanceMeQuerySchema}: optional {@code month} as "YYYY-MM". */
public record AttendanceMeQuery(String month) {
}
