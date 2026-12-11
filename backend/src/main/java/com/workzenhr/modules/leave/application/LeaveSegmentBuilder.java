package com.workzenhr.modules.leave.application;

import com.workzenhr.modules.leave.domain.LeaveRequest;
import com.workzenhr.modules.leave.domain.LeaveRequestSegment;
import com.workzenhr.modules.leave.domain.LeaveType;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntSupplier;

/**
 * Per-leave-year segment planning for leave-request create/decide, extracted
 * from {@link LeaveRequestServiceImpl} without behaviour change.
 *
 * <p>Day counting is delegated to {@link LeaveAccrualService#countLeaveDays}
 * (the V16 sandwich-aware counter in {@code LeaveAccrualServiceImpl},
 * public via the interface — no visibility change needed): the facade
 * supplies the leave-year ranges, weekly-off list and holiday list
 * (holidays fetched only for non-NONE sandwich policies, exactly as
 * before), and this builder applies the half-day 0.5 adjustment and drops
 * zero-day segments. {@code NONE} therefore preserves pre-V16 counting
 * byte-identically (see {@code LeavePolicyV16Test} sandwich matrix).
 */
final class LeaveSegmentBuilder {

    private LeaveSegmentBuilder() {
    }

    /** One planned per-leave-year slice of a new request (before balance reservation). */
    record PlannedSegment(Integer year, String startDate, String endDate, BigDecimal days) {
    }

    /** One persisted segment (or the legacy fallback) as a balance-move part. */
    record SegmentPart(Integer year, BigDecimal days) {
    }

    /** Planned segments plus their total; segments are the positive-day slices only. */
    record PlannedLeave(List<PlannedSegment> segments, BigDecimal totalDays) {
    }

    /** TS {@code normalizeWeeklyOffDays}: absent → Sunday-only [0]; list → 0..6 ints, deduped, sorted (empty stays empty). */
    static List<Integer> normalizeWeeklyOffDays(List<Integer> weeklyOffDays) {
        if (weeklyOffDays == null) {
            return List.of(0);
        }
        return weeklyOffDays.stream()
                .filter(d -> d != null && d >= 0 && d <= 6)
                .distinct()
                .sorted()
                .toList();
    }

    /** Sandwich policy of a type, defaulting null to NONE (the pre-V16 behaviour). */
    static String sandwichPolicyOf(LeaveType leaveType) {
        return leaveType.getSandwichPolicy() == null ? "NONE" : leaveType.getSandwichPolicy();
    }

    /**
     * Whether tenant holidays must be fetched for counting: only non-NONE
     * sandwich policies consult the holiday read path; NONE (default) never
     * fetches, preserving pre-V16 semantics exactly.
     */
    static boolean fetchHolidays(String sandwichPolicy, LeaveHolidayDatesReader holidayDatesReader) {
        return !sandwichPolicy.equalsIgnoreCase("NONE") && holidayDatesReader != null;
    }

    /**
     * Count (via the accrual sandwich counter) and half-day-adjust each
     * leave-year range; zero-day segments are dropped. The facade supplies
     * ranges/holidays/weekly-offs and persists the result.
     */
    static PlannedLeave plan(List<LeaveYearSegmentRange> segmentRanges, LeaveAccrualService accrual,
                             List<String> holidayDates, List<Integer> weeklyOffDays,
                             String sandwichPolicy, Integer sandwichMaxDays, boolean halfDay) {
        List<PlannedSegment> planned = new ArrayList<>();
        BigDecimal totalDays = BigDecimal.ZERO;
        for (LeaveYearSegmentRange range : segmentRanges) {
            BigDecimal days = accrual.countLeaveDays(
                    range.startDate(), range.endDate(), holidayDates, weeklyOffDays,
                    sandwichPolicy, sandwichMaxDays);
            if (halfDay) {
                // Single working day only (validated by the facade): debit 0.5.
                days = days.signum() > 0 ? new BigDecimal("0.5") : BigDecimal.ZERO;
            }
            if (days.signum() > 0) {
                planned.add(new PlannedSegment(range.year(), range.startDate(), range.endDate(), days));
                totalDays = totalDays.add(days);
            }
        }
        return new PlannedLeave(planned, totalDays);
    }

    /** New PENDING request row for a create (facade persists, then attaches the segments). */
    static LeaveRequest newPendingRequest(String tenantId, String employeeId, LeaveType leaveType,
                                          String startDate, String endDate, BigDecimal totalDays,
                                          boolean halfDay, String reason) {
        LeaveRequest request = new LeaveRequest();
        request.setTenantId(tenantId);
        request.setEmployeeId(employeeId);
        request.setLeaveType(leaveType);
        request.setStartDate(startDate);
        request.setEndDate(endDate);
        request.setDays(totalDays);
        request.setHalfDay(halfDay);
        request.setReason(reason);
        request.setStatus("PENDING");
        return request;
    }

    /** Build the {@link LeaveRequestSegment} entities for the reserved planned segments (facade persists). */
    static List<LeaveRequestSegment> buildSegments(String tenantId, LeaveRequest request,
                                                   List<PlannedSegment> reserved) {
        List<LeaveRequestSegment> segments = new ArrayList<>();
        for (PlannedSegment segment : reserved) {
            LeaveRequestSegment entity = new LeaveRequestSegment();
            entity.setTenantId(tenantId);
            entity.setLeaveRequest(request);
            entity.setYear(segment.year());
            entity.setDays(segment.days());
            entity.setStartDate(segment.startDate());
            entity.setEndDate(segment.endDate());
            segments.add(entity);
        }
        return segments;
    }

    /**
     * Balance-move parts for a persisted request: its segments when usable,
     * otherwise the legacy single-part fallback (start-date leave year,
     * supplied lazily so the accrual year lookup runs only on the fallback
     * path, exactly as before).
     */
    static List<SegmentPart> segmentParts(List<LeaveRequestSegment> segments,
                                          IntSupplier fallbackYear, BigDecimal fallbackDays) {
        List<SegmentPart> parts = new ArrayList<>();
        if (segments != null && !segments.isEmpty()) {
            for (LeaveRequestSegment segment : segments) {
                if (segment != null && segment.getYear() != null && segment.getDays() != null) {
                    parts.add(new SegmentPart(segment.getYear(), segment.getDays()));
                }
            }
            if (!parts.isEmpty()) {
                return parts;
            }
        }
        parts.add(new SegmentPart(fallbackYear.getAsInt(), fallbackDays));
        return parts;
    }
}
