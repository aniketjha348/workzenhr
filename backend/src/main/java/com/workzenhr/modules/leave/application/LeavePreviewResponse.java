package com.workzenhr.modules.leave.application;

import java.math.BigDecimal;
import java.util.List;

/**
 * Read-only eligibility preview for a leave request that has not been
 * submitted yet: the day count the create path would compute, per-segment
 * balance context, and every policy gate that would reject or warn - so the
 * employee sees <em>why</em> before writing.
 *
 * <p>Mirrors {@link LeaveRequestService#createLeaveRequest} gates; the
 * create path stays authoritative (the preview is advisory and does not
 * reserve anything).
 *
 * @param exceedBalance overall over-balance behaviour:
 *        {@code WITHIN} (fits), {@code NEGATIVE_ALLOWED} (type allows a
 *        negative balance - warning), {@code UNPAID_LOP} (unpaid type -
 *        excess becomes loss of pay - warning), {@code BLOCKED} (paid type
 *        that does not allow a negative balance - blocking). A blocked
 *        segment wins over the warning states.
 * @param eligible eligibility for the type as of the start date:
 *        {@code null} when the type restricts but the employee facts are
 *        unknown (cannot be evaluated); true/false otherwise.
 */
public record LeavePreviewResponse(
        String leaveTypeId,
        String employeeId,
        String startDate,
        String endDate,
        BigDecimal days,
        /** Working days before sandwich/half-day adjustment (same holiday input as the counter). */
        int baseWorkingDays,
        boolean halfDay,
        String halfDaySession,
        List<LeavePreviewSegmentDTO> segments,
        String exceedBalance,
        List<String> blockingReasons,
        List<String> warnings,
        List<LeavePreviewBlackoutDTO> blackouts,
        boolean overlapsExistingRequest,
        int weeklyOffDaysInRange,
        List<String> holidayDatesInRange,
        String sandwichPolicy,
        boolean documentRequired,
        Integer documentRequiredAfterDays,
        boolean documentProvided,
        boolean eligibilityRestricted,
        Boolean eligible,
        LeavePreviewStaffingDTO staffing) {
}
