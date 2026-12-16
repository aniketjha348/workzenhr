package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.HolidayType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/** Mirrors TS {@code HolidayCreateSchema}; type defaults to PUBLIC in the service. */
public record HolidayCreateRequest(
        @NotBlank @Size(max = 80) String name, @NotNull LocalDate date, HolidayType type) {
}
