package com.workzenhr.modules.leave.application;

import java.util.List;

/**
 * Read path for tenant holiday dates inside the leave module: a
 * tenant-scoped, read-only SQL projection over the attendance-owned
 * {@code holiday} table (reports-module precedent — e.g.
 * {@code OverviewServiceImpl.upcomingHolidays}). The leave module imports
 * no attendance code; attendance module edits are out of scope here.
 */
public interface LeaveHolidayDatesReader {

    /** Holiday dates (YYYY-MM-DD) inside [fromDate, toDate] inclusive, ascending. */
    List<String> holidayDates(String tenantId, String fromDate, String toDate);
}
