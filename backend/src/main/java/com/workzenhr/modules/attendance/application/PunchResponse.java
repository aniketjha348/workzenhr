package com.workzenhr.modules.attendance.application;

/** check-in/check-out payload: {@code { record }} (TS wraps the DTO in both routes). */
public record PunchResponse(AttendanceRecordDTO record) {
}
