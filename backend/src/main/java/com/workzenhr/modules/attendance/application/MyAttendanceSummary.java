package com.workzenhr.modules.attendance.application;

/** Summary block of GET /attendance/me (attendance-record.service getMyAttendance). */
public record MyAttendanceSummary(
        Integer present,
        Integer late,
        Integer absent,
        Integer onLeave,
        Integer halfDay,
        Integer holiday,
        Integer totalMinutes,
        Integer overtimeMinutes) {
}
