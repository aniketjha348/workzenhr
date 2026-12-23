package com.workzenhr.modules.attendance.domain;

/** Prisma {@code AttendanceRecord.status}: PRESENT | LATE | ABSENT | ON_LEAVE | HALF_DAY | HOLIDAY | WFH. */
public enum AttendanceStatus {
    PRESENT,
    LATE,
    ABSENT,
    ON_LEAVE,
    HALF_DAY,
    HOLIDAY,
    /** Approved work-from-home marker (V80): present for summaries, never LOP. */
    WFH
}
