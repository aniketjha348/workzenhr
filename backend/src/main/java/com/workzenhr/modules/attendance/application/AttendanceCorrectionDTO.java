package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.CorrectionStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** Mirrors TS {@code AttendanceCorrectionDTO} (types.ts). */
public record AttendanceCorrectionDTO(
        String id,
        String attendanceId,
        String employeeId,
        String employeeName,
        LocalDate date,
        LocalDateTime requestedCheckIn,
        LocalDateTime requestedCheckOut,
        String reason,
        CorrectionStatus status,
        String reviewNote,
        LocalDateTime createdAt) {
}
