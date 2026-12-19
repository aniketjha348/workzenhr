package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.CorrectionStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Mirrors TS {@code AttendanceCorrectionDTO} (types.ts).
 *
 * <p>{@code pendingApproval}/{@code nextLevel} are set only on a review
 * response that recorded an intermediate approval-chain decision: the request
 * stays {@code PENDING} and {@code nextLevel} names the level still owed.
 */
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
        LocalDateTime createdAt,
        Boolean pendingApproval,
        Integer nextLevel,
        String evidenceUrl) {

    /** Row without chain progress (lists, create, final decisions). */
    public AttendanceCorrectionDTO(String id, String attendanceId, String employeeId, String employeeName,
                                   LocalDate date, LocalDateTime requestedCheckIn,
                                   LocalDateTime requestedCheckOut, String reason,
                                   CorrectionStatus status, String reviewNote, LocalDateTime createdAt) {
        this(id, attendanceId, employeeId, employeeName, date, requestedCheckIn, requestedCheckOut,
                reason, status, reviewNote, createdAt, null, null, null);
    }
}
