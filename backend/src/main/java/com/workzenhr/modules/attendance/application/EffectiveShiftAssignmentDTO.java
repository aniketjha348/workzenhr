package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.ShiftAssignmentSourceType;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** V13 effective-dated shift assignment row (employee or group source). */
public record EffectiveShiftAssignmentDTO(
        String id,
        String tenantId,
        String employeeId,
        ShiftAssignmentSourceType sourceType,
        String sourceId,
        String shiftId,
        LocalDate effectiveFrom,
        LocalDate effectiveTo,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
