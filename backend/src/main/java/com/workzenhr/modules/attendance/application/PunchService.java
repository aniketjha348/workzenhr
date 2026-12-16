package com.workzenhr.modules.attendance.application;

/**
 * Self punch operations (TS: punch.service.server.ts — checkIn / checkOut,
 * incl. overnight shift-date attribution and conditional punch claims).
 * Implementations are ported later; this skeleton declares the contract only.
 */
public interface PunchService {

    /** POST /attendance/check-in — self punch-in. */
    AttendanceRecordDTO checkIn(PunchActorContext context);

    /** POST /attendance/check-out — self punch-out. */
    AttendanceRecordDTO checkOut(PunchActorContext context);
}
