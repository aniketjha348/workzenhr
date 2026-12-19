package com.workzenhr.modules.performance.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Create body for a PIP (issue #113). */
public record PipCreateRequestDTO(
        @NotBlank @Size(max = 255) String employeeId,
        @Size(max = 255) String managerEmployeeId,
        @NotBlank @Size(min = 3, max = 160) String title,
        @Size(max = 2000) String reason,
        @NotEmpty List<@Valid PipObjectiveDTO> objectives,
        @NotBlank @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String startDate,
        @NotBlank @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String endDate,
        List<@Valid PipCheckinDTO> checkins
) {
}
