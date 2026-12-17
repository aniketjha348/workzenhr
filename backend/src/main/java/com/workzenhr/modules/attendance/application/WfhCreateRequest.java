package com.workzenhr.modules.attendance.application;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/** POST payload to request Work From Home for an inclusive date range. */
public record WfhCreateRequest(
        @NotNull LocalDate startDate,
        @NotNull LocalDate endDate,
        Boolean halfDay,
        @Size(max = 500) String reason) {
}
