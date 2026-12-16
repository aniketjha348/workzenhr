package com.workzenhr.modules.attendance.application;

import java.util.List;

/** GET /attendance/holidays payload: {@code { rows, year }}. */
public record HolidayListResponse(List<HolidayDTO> rows, Integer year) {
}
