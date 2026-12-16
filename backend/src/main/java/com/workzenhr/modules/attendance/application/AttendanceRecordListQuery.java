package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.AttendanceStatus;
import java.time.LocalDate;

/** Mirrors TS {@code AttendanceRecordListQuerySchema} (attendance-record.schema). All fields optional. */
public record AttendanceRecordListQuery(
        LocalDate date,
        LocalDate from,
        LocalDate to,
        String employeeId,
        AttendanceStatus status,
        Integer page,
        Integer pageSize) {
}
