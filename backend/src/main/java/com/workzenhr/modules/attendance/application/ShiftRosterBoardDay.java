package com.workzenhr.modules.attendance.application;

import java.time.LocalDate;

/**
 * One column of the weekly/monthly shift roster board: the calendar date plus
 * any tenant holiday falling on it. {@code holidayType} is null when the day
 * is not a holiday.
 */
public record ShiftRosterBoardDay(
        LocalDate date,
        String dayOfWeek,
        String holidayName,
        String holidayType) {
}
