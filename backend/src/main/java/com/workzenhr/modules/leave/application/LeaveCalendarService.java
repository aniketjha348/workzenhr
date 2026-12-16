package com.workzenhr.modules.leave.application;

/**
 * Port of TS services/leave-calendar.service.server.ts (interface only).
 * GET /leave/calendar?month=YYYY-MM (perm leave:read_all): per-day
 * holidays (attendance module data, cross-module TODO) and APPROVED
 * leave clipped to the month. Default month = current month in the
 * tenant timezone.
 */
public interface LeaveCalendarService {

    LeaveCalendarResponse getLeaveCalendar(LeaveActorContext ctx, LeaveCalendarQuery query);
}
