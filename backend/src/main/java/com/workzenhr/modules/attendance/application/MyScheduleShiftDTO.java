package com.workzenhr.modules.attendance.application;

/**
 * The scheduled shift for one day of the employee's own schedule. Times are
 * "HH:MM" in the tenant timezone; {@code overnight} is true when the shift
 * ends at or after midnight ({@code endTime <= startTime}), in which case the
 * shift ends on the following calendar day.
 */
public record MyScheduleShiftDTO(
        String id,
        String name,
        String startTime,
        String endTime,
        int breakMinutes,
        int expectedMinutes,
        String shiftType,
        boolean overnight,
        boolean defaultShift) {
}
