package com.workzenhr.modules.leave.application;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Employee attributes the leave policy layer needs, read inside the leave
 * module via a tenant-scoped SQL read-model over the employees-owned
 * {@code employee} table (reports-module precedent; no business-module
 * import). Absent row = facts unknown, and eligibility treats unknown as
 * eligible (see {@link LeaveEligibilityPolicy#isEligible}).
 *
 * <p>{@code joiningDate}/{@code exitDate} stay YYYY-MM-DD strings, mirroring
 * the employee entity.
 */
public record LeaveEmployeeFacts(
        String id,
        String departmentId,
        String designationId,
        String locationId,
        String employmentType,
        String joiningDate,
        String exitDate,
        String employmentStatus,
        Integer probationMonths,
        Instant confirmedAt) {

    /**
     * On probation as of {@code asOf}: lifecycle status PROBATION, or
     * not-yet-confirmed while still inside the probation window derived
     * from joining date + probationMonths.
     */
    public boolean onProbationAt(LocalDate asOf) {
        if ("PROBATION".equalsIgnoreCase(employmentStatus == null ? "" : employmentStatus.trim())) {
            return true;
        }
        if (confirmedAt != null || probationMonths == null || probationMonths <= 0) {
            return false;
        }
        long tenure = LeaveEligibilityPolicy.completeMonthsBetween(joiningDate, asOf);
        return tenure >= 0 && tenure < probationMonths;
    }
}
