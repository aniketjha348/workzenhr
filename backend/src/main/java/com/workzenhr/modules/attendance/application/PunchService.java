package com.workzenhr.modules.attendance.application;

/**
 * Self punch operations (TS: punch.service.server.ts — checkIn / checkOut,
 * incl. overnight shift-date attribution and conditional punch claims).
 * Implementations are ported later; this skeleton declares the contract only.
 */
public interface PunchService {

    /** POST /attendance/check-in — self punch-in without a location. */
    default AttendanceRecordDTO checkIn(PunchActorContext context) {
        return checkIn(context, null);
    }

    /** POST /attendance/check-in — self punch-in with optional browser location. */
    AttendanceRecordDTO checkIn(PunchActorContext context, PunchGeo geo);

    /** POST /attendance/check-out — self punch-out without a location. */
    default AttendanceRecordDTO checkOut(PunchActorContext context) {
        return checkOut(context, null);
    }

    /** POST /attendance/check-out — self punch-out with optional browser location. */
    AttendanceRecordDTO checkOut(PunchActorContext context, PunchGeo geo);
}
