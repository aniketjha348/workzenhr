package com.workzenhr.modules.leave.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.leave.domain.LeaveBlackout;
import com.workzenhr.modules.leave.domain.LeaveRequest;
import com.workzenhr.modules.leave.domain.LeaveType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Pure validation/gate predicates for leave-request create/decide, extracted
 * from {@link LeaveRequestServiceImpl} without behaviour change: every
 * message, check order and short-circuit is preserved verbatim. The facade
 * performs the DB reads (employee facts, blackout rows, balances) and passes
 * the facts in; this class only decides. Eligibility/blackout/half-day and
 * the exceed-balance gate live here (V16); the pre-V16 equivalents
 * (null reader = eligible, null blackout repo = no gate, paid-only balance
 * check) are retained by passing the already-read facts/sentinels from the
 * facade exactly as before.
 */
final class LeaveRequestValidator {

    private LeaveRequestValidator() {
    }

    /** Parsed create inputs after the shape/window checks (facade re-reads raw strings from the body). */
    record CreateInputs(LocalDate start, LocalDate end, String reason) {
    }

    /**
     * Create shape checks in original order: employee link, body presence,
     * real ordered dates, trimmed reason length, TS range window
     * [-365d, +730d] in the tenant zone.
     */
    static CreateInputs validateCreateInputs(LeaveActorContext ctx, String employeeId,
                                             CreateLeaveRequestRequest body) {
        if (employeeId == null || employeeId.isBlank()) {
            throw new BusinessException("Your account is not linked to an employee profile.");
        }
        if (body == null) {
            throw new BusinessException("Leave request dates are required.");
        }
        LocalDate start = LeaveAccrualServiceImpl.parseOrNull(body.startDate());
        LocalDate end = LeaveAccrualServiceImpl.parseOrNull(body.endDate());
        if (start == null || end == null || start.isAfter(end)) {
            throw new BusinessException("startDate and endDate must be real calendar dates, startDate not after endDate.");
        }
        String reason = body.reason() == null ? "" : body.reason().trim();
        if (reason.length() < 3 || reason.length() > 400) {
            throw new BusinessException("Reason must be between 3 and 400 characters.");
        }
        LocalDate today = LeaveBalanceServiceImpl.todayInZone(ctx.timezone());
        if (start.isBefore(today.minusDays(365)) || end.isAfter(today.plusDays(730))) {
            throw new BusinessException("Leave dates must be within the last 12 months and the next 24 months.");
        }
        return new CreateInputs(start, end, reason);
    }

    /** True when an eligibility facts lookup is needed (stored policy restricts something). */
    static boolean eligibilityLookupRequired(LeaveType leaveType) {
        return leaveType.getEligibilityJson() != null && !leaveType.getEligibilityJson().isBlank()
                && !LeaveEligibilityPolicy.parseLenient(leaveType.getEligibilityJson()).isUnrestricted();
    }

    /** V16 eligibility gate on request create (as of the leave start date); null facts = eligible. */
    static void requireEligible(LeaveType leaveType, LeaveEmployeeFacts facts, LocalDate asOf) {
        if (leaveType.getEligibilityJson() == null || leaveType.getEligibilityJson().isBlank()) {
            return;
        }
        LeaveEligibilityPolicy policy = LeaveEligibilityPolicy.parseLenient(leaveType.getEligibilityJson());
        if (policy.isUnrestricted()) {
            return;
        }
        if (facts != null && !policy.isEligible(facts, asOf)) {
            throw new BusinessException("You are not eligible for this leave type.");
        }
    }

    /** V16 blackout gate on request create; {@code overlapping} is the facade's repository result (may be null). */
    static void requireNotBlackedOut(List<LeaveBlackout> overlapping) {
        if (overlapping != null && !overlapping.isEmpty()) {
            LeaveBlackout first = overlapping.get(0);
            String suffix = first != null && first.getReason() != null && !first.getReason().isBlank()
                    ? " (" + first.getReason().trim() + ")" : "";
            throw new BusinessException(
                    "Leave cannot be applied during a blackout period." + suffix);
        }
    }

    /** V16 half-day gate: a half-day request must be a single calendar day. */
    static void requireSingleDayForHalfDay(boolean halfDay, LocalDate start, LocalDate end) {
        if (halfDay && !start.equals(end)) {
            throw new BusinessException("Half-day leave can only be applied for a single day.");
        }
    }

    /**
     * V64 half-day session (AM/PM): optional (legacy clients send none), but
     * when present it must be AM or PM and only on a half-day request.
     * Returns the normalized session or null.
     */
    static String normalizeHalfDaySession(boolean halfDay, String session) {
        if (session == null || session.isBlank()) {
            return null;
        }
        String normalized = session.trim().toUpperCase();
        if (!normalized.equals("AM") && !normalized.equals("PM")) {
            throw new BusinessException("Half-day session must be AM or PM.");
        }
        if (!halfDay) {
            throw new BusinessException("A half-day session (AM/PM) can only be set on a half-day request.");
        }
        return normalized;
    }

    /**
     * V64 supporting-document rule: when the leave type sets a threshold and
     * the request is longer than it, a document reference is mandatory.
     */
    static void requireDocumentForLongRequest(LeaveType leaveType, BigDecimal totalDays, String documentNote) {
        Integer threshold = leaveType == null ? null : leaveType.getDocumentRequiredAfterDays();
        if (threshold == null || totalDays == null
                || totalDays.compareTo(BigDecimal.valueOf(threshold)) <= 0) {
            return;
        }
        if (documentNote == null || documentNote.isBlank()) {
            throw new BusinessException(
                    "A supporting document is required for requests longer than " + threshold + " days.");
        }
    }

    /** Cross-leave-year gate: spanning requests need the tenant policy to allow them. */
    static void requireCrossYearAllowed(int segmentRangeCount, Boolean allowCrossYearLeave) {
        if (segmentRangeCount > 1 && !Boolean.TRUE.equals(allowCrossYearLeave)) {
            throw new BusinessException(
                    "This request spans two leave years and your organisation does not allow cross-year leave. "
                            + "Please apply separately for each leave year.");
        }
    }

    /**
     * V16 exceed-balance gate: block (default, pre-V16) unless the type
     * allows a negative balance. Unpaid types skip the check (decided by the
     * facade's allowance computation, unchanged).
     */
    static void requireWithinAllowance(LeaveType leaveType, BigDecimal used, BigDecimal pending,
                                       BigDecimal segmentDays, BigDecimal allowance, Integer year) {
        boolean mayExceed = Boolean.TRUE.equals(leaveType.getAllowNegativeBalance());
        if (Boolean.TRUE.equals(leaveType.getIsPaid()) && !mayExceed
                && used.add(pending).add(segmentDays).compareTo(allowance) > 0) {
            throw new BusinessException(
                    "Not enough leave balance for the " + year + " leave year.");
        }
    }

    /** Create gate: the counted range must contain at least one working (or half) day. */
    static void requireNonZeroTotalDays(BigDecimal totalDays) {
        if (totalDays.signum() == 0) {
            throw new BusinessException(
                    "The selected range contains no working days (weekly off days and holidays are excluded).");
        }
    }

    /** Create gate: no overlapping PENDING/APPROVED request of the same employee (facade reads it). */
    static void requireNoOverlap(Optional<LeaveRequest> overlap) {
        if (overlap != null && overlap.isPresent()) {
            throw new BusinessException(
                    "You already have a pending or approved leave request overlapping these dates.");
        }
    }

    /** Decision action normalisation: trim/lowercase, only approve|reject|cancel. */
    static String normalizeAction(LeaveRequestActionRequest body) {
        if (body == null || body.action() == null) {
            throw new BusinessException("An action (approve, reject or cancel) is required.");
        }
        String action = body.action().trim().toLowerCase();
        if (!action.equals("approve") && !action.equals("reject") && !action.equals("cancel")) {
            throw new BusinessException("Unknown leave request action: " + body.action());
        }
        return action;
    }

    /** Decide gate: a rejection always carries a reason for the requester. */
    static void requireRejectionReason(String action, String note) {
        if ("reject".equals(action) && (note == null || note.isBlank())) {
            throw new BusinessException("A rejection reason is required.");
        }
    }

    /** Decide gate: only PENDING requests can be decided/cancelled. */
    static void requirePending(LeaveRequest request) {
        if (!"PENDING".equals(request.getStatus())) {
            throw new BusinessException("Only pending leave requests can be approved, rejected or cancelled.");
        }
    }

    /** Cancel gate: requester only. */
    static void requireRequesterCanCancel(LeaveActorContext ctx, LeaveRequest request) {
        if (ctx.employeeId() == null || !ctx.employeeId().equals(request.getEmployeeId())) {
            throw new BusinessException("Only the requester can cancel this leave request.");
        }
    }

    /**
     * Approve/reject authority (see facade class docs for the deferred
     * manager branch): no self-approval, then leave:approve permission AND
     * an HR/OWNER role.
     */
    static void requireApproverAuthority(LeaveActorContext ctx, LeaveRequest request) {
        if (request.getEmployeeId() != null && request.getEmployeeId().equals(ctx.employeeId())) {
            throw new BusinessException("You cannot approve or reject your own leave request.");
        }
        boolean hrOrOwner = ctx.actorRole() != null
                && (ctx.actorRole().equals("OWNER") || ctx.actorRole().equals("HR_ADMIN")
                        || ctx.actorRole().equals("HR_MANAGER"));
        if (!LeaveBalanceServiceImpl.hasPermission(ctx, "leave:approve") || !hrOrOwner) {
            throw new BusinessException("You do not have permission to approve or reject leave requests.");
        }
    }
}
