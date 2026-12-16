package com.workzenhr.modules.attendance.application;

import java.time.LocalDate;

/**
 * Effective-dated shift assignments (V13): create/list/delete assignment rows
 * and preview resolution. The legacy single-assignment endpoint
 * ({@code POST /attendance/shifts/assign} -&gt; {@code Employee.shiftId}) is
 * unchanged; assignment rows outrank it in {@link ShiftAssignmentResolver}.
 */
public interface ShiftAssignmentService {

    EffectiveShiftAssignmentDTO createAssignment(
            ShiftActorContext context, EffectiveShiftAssignmentCreateRequest request);

    EffectiveShiftAssignmentListResponse listAssignments(
            ShiftActorContext context, EffectiveShiftAssignmentQuery query);

    boolean deleteAssignment(ShiftActorContext context, String id);

    /** Preview: which shift applies to this employee context on this date, and why. */
    ShiftResolutionDTO resolvePreview(
            ShiftActorContext context, EmployeeAssignmentContext employee, LocalDate date);
}
