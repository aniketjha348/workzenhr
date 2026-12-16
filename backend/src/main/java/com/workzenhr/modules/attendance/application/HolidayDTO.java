package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.HolidayType;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Mirrors TS {@code HolidayDTO} plus the {@code HolidayRow} superset fields
 * (tenantId/createdAt/updatedAt).
 */
public record HolidayDTO(
        String id,
        String name,
        LocalDate date,
        HolidayType type,
        String tenantId,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
