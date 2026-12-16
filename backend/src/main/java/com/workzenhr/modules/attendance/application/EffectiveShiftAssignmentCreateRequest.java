package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.ShiftAssignmentSourceType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * Create one effective-dated assignment. For EMPLOYEE, {@code sourceId} is the
 * employee id; for group sources it is the department/team/location/
 * designation id. {@code effectiveTo} null means open-ended; the
 * effectiveTo &gt;= effectiveFrom rule is enforced by the service (and DB CHECK).
 */
public record EffectiveShiftAssignmentCreateRequest(
        @NotNull ShiftAssignmentSourceType sourceType,
        @NotBlank @Size(max = 255) String sourceId,
        @NotBlank @Size(max = 255) String shiftId,
        @NotNull LocalDate effectiveFrom,
        LocalDate effectiveTo) {
}
