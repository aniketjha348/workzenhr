package com.workzenhr.modules.attendance.application;

/**
 * Shift operations (TS: shift.service.server.ts — listShifts / createShift /
 * patchShift / deleteShift / assignShift, incl. the single-default rule).
 * Implementations are ported later; this skeleton declares the contract only.
 */
public interface ShiftService {

    /** GET /attendance/shifts — shifts with assignedCount plus the capped roster. */
    ShiftListResponse listShifts(ShiftActorContext context);

    /** POST /attendance/shifts — create; a new default unsets the others. */
    ShiftDTO createShift(ShiftActorContext context, ShiftCreateRequest request);

    /** PATCH /attendance/shifts/{id} — promoting to default demotes the others. */
    ShiftDTO patchShift(ShiftActorContext context, String id, ShiftPatchRequest request);

    /** DELETE /attendance/shifts/{id} — soft delete; returns true on success. */
    boolean deleteShift(ShiftActorContext context, String id);

    /** POST /attendance/shifts/assign — per-employee assignment (null shiftId clears). */
    ShiftAssignmentDTO assignShift(ShiftActorContext context, ShiftAssignRequest request);
}
