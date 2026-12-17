package com.workzenhr.modules.attendance.application;

import java.time.LocalDate;
import java.util.List;

/**
 * Employee self-service schedule payload. {@code timezone} is the tenant IANA
 * zone used to compute {@code today} and the default window.
 */
public record MyScheduleResponse(String timezone, LocalDate today, List<MyScheduleDayDTO> days) {
}
