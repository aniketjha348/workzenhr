package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.HolidayType;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/** Mirrors TS {@code HolidayPatchSchema}: every field optional (null = unchanged). */
public record HolidayPatchRequest(
        @Size(min = 1, max = 80) String name, LocalDate date, HolidayType type) {
}
