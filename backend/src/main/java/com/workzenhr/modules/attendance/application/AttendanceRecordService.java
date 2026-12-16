package com.workzenhr.modules.attendance.application;

/**
 * Attendance records operations (TS: attendance-record.service.server.ts —
 * listAttendanceRecords / getMyAttendance / getAttendanceSummary).
 * Implementations are ported later; this skeleton declares the contract only.
 */
public interface AttendanceRecordService {

    /** GET /attendance — all tenant records with attendance:read_all, else own only. */
    AttendanceRecordListResponse listAttendanceRecords(
            AttendanceRecordActorContext context, AttendanceRecordListQuery query);

    /** GET /attendance/me — own records for a month, with summary counts. */
    MyAttendanceResponse getMyAttendance(AttendanceRecordActorContext context, AttendanceMeQuery query);

    /** GET /attendance/summary — per-day / per-employee aggregates over a range. */
    AttendanceSummaryResponse getAttendanceSummary(
            AttendanceRecordActorContext context, AttendanceSummaryQuery query);
}
