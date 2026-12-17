package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.AttendanceStatus;
import com.workzenhr.modules.attendance.domain.CorrectionStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Mirrors TS {@code AttendanceRecordDTO} (types.ts). {@code employeeName} /
 * {@code employeeCode} are joined from the employees module at service time.
 */
public record AttendanceRecordDTO(
        String id,
        String employeeId,
        String employeeName,
        String employeeCode,
        LocalDate date,
        LocalDateTime checkIn,
        LocalDateTime checkOut,
        Integer workedMinutes,
        AttendanceStatus status,
        Integer lateMinutes,
        Integer overtimeMinutes,
        CorrectionStatus correctionStatus,
        String source,
        Double checkInLatitude,
        Double checkInLongitude,
        Double checkInAccuracyMeters,
        Double checkOutLatitude,
        Double checkOutLongitude,
        Double checkOutAccuracyMeters) {
}
