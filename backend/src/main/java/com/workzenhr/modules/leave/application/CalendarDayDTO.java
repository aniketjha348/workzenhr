package com.workzenhr.modules.leave.application;

import java.util.List;

/** One calendar day: {@code { date, holidays: [{name}], leaves: [...] }}. */
public record CalendarDayDTO(
        String date,
        List<CalendarHolidayDTO> holidays,
        List<CalendarLeaveDTO> leaves) {
}
