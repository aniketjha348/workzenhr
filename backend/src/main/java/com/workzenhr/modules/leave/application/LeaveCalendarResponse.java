package com.workzenhr.modules.leave.application;

import java.util.List;

/**
 * GET /api/v1/tenant/leave/calendar payload: {@code { month, days }}.
 * {@code days} has one entry per calendar day of the month.
 */
public record LeaveCalendarResponse(String month, List<CalendarDayDTO> days) {
}
