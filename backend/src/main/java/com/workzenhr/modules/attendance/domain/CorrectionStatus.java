package com.workzenhr.modules.attendance.domain;

/**
 * Prisma {@code AttendanceCorrection.status} and the mirrored
 * {@code AttendanceRecord.correctionStatus}: PENDING | APPROVED | REJECTED.
 */
public enum CorrectionStatus {
    PENDING,
    APPROVED,
    REJECTED
}
