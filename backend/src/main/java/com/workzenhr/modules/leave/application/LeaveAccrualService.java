package com.workzenhr.modules.leave.application;

import java.math.BigDecimal;
import java.util.List;

/**
 * Port of the pure TS calculators (no impl here):
 * calculators/leave-accrual.ts ({@link #accruedDaysForPeriod}),
 * calculators/leave-balance.ts (carry-forward chain + pending/used
 * transitions), calculators/leave-year.ts (leave-year policy + range
 * splitting), plus the shared hr-logic helpers they depend on
 * ({@link #carryForwardDays}, {@link #countWorkingDays} - those live in
 * shared TS utils; impl phase decides whether they move to common).
 *
 * Accrual rules (leave-accrual.ts): UPFRONT credits amount once in the
 * period containing the cycle anchor (employment-window intersected);
 * MONTHLY prorates by employed days in period; ANNIVERSARY credits per
 * work anniversary strictly after joining (29-Feb -&gt; 28-Feb non-leap).
 * Ceiling caps at cycle headroom. Guards: zero/negative/non-finite
 * amount, reversed/invalid period, no employment overlap -&gt; 0; result
 * always finite, &gt;= 0, 2dp.
 */
public interface LeaveAccrualService {

    /** Hard bound on the backward carry-forward walk (TS BE-N11). */
    int CARRY_FORWARD_MAX_YEARS_BACK = 10;

    /** Days credited for one period under the leave type's accrual model. */
    BigDecimal accruedDaysForPeriod(LeaveAccrualInput input);

    /** Effective first month (1-12) of the leave year for the tenant policy. */
    int leaveYearStartMonth(String leaveYearType, Integer leaveYearStartMonth);

    /** Leave-year label (calendar year the leave year starts in) of a date. */
    int leaveYearOf(String dateStr, String leaveYearType, Integer leaveYearStartMonth);

    /** Inclusive YYYY-MM-DD bounds of a leave year. */
    LeaveYearBounds leaveYearBounds(int year, String leaveYearType, Integer leaveYearStartMonth);

    /**
     * Partition [startDate, endDate] at leave-year boundaries, ascending;
     * empty for invalid/reversed range.
     */
    List<LeaveYearSegmentRange> splitDateRangeByLeaveYear(
            String startDate, String endDate, String leaveYearType, Integer leaveYearStartMonth);

    /**
     * Carry-forward into targetYear from prior-year rows: walk backward
     * while contiguous rows exist (bounded by maxYearsBack), then fold
     * forward CF(Y+1) = carryForwardDays(row Y with CF(Y), cap). Earliest
     * row contributes its stored carriedForward as base; rows at/after
     * targetYear ignored; a gap ends the chain; pending ignored.
     */
    BigDecimal carriedForwardFromChain(
            List<CarryForwardChainRow> rows, int targetYear, Integer cap, int maxYearsBack);

    /**
     * V16: {@link #carriedForwardFromChain(List, int, Integer, int)} with
     * carry-forward expiries subtracted per year: {@code expiredByYear} maps a
     * leave year to the days of carry-forward into that year already expired
     * (EXPIRED ledger entries). Each row's carried-in is reduced by its own
     * year's expiry before folding, and the target year's expiry is subtracted
     * from the result. Null/empty map = the 4-arg behaviour.
     */
    BigDecimal carriedForwardFromChain(
            List<CarryForwardChainRow> rows, int targetYear, Integer cap, int maxYearsBack,
            java.util.Map<Integer, BigDecimal> expiredByYear);

    /**
     * V16: expired carry-forward day magnitudes per leave year for one
     * (employee, type), summed from EXPIRED ledger entries
     * (note {@code EXPIRED:CF:<year>}) over {@code years}.
     */
    java.util.Map<Integer, BigDecimal> expiredCarryForwardByYear(
            String tenantId, String employeeId, String leaveTypeId, java.util.Collection<Integer> years);

    /**
     * Shared TS carryForwardDays: leftover = max(0, entitled +
     * carriedForward - used), capped (null cap = uncapped).
     * PRECONDITION: carriedForward must be the computed CF INTO prev's
     * year (chain-folded), not the raw stored column.
     */
    BigDecimal carryForwardDays(BigDecimal entitled, BigDecimal used, BigDecimal carriedForward, Integer cap);

    /** Cancel/reject: give reserved pending days back, clamped at zero. Fractional since V16. */
    PendingRelease releasePending(BigDecimal pending, BigDecimal days);

    /** Approve: move reserved days pending -&gt; used (clamped at zero). Fractional since V16. */
    PendingToUsedMove movePendingToUsed(BigDecimal pending, BigDecimal used, BigDecimal days);

    /**
     * Port of TS daily-ops step 6 {@code postLeaveAccruals}
     * (infrastructure/queue/jobs/daily-ops-leave-accrual.server.ts):
     * MONTHLY/ANNIVERSARY posting only (UPFRONT no-op). Per type
     * (amount &gt; 0) and non-EXITED employee: credit for the current month
     * intersected with [joiningDate, exitDate], ceiling against the cycle
     * sum already posted; dedupe via ledger note stamp
     * {@code ACCRUAL:YYYY-MM} (no period-key column) plus in-transaction
     * recheck under the balance row lock; lazy-creates the balance with
     * entitled = annualQuota, then entitled += credit and writes a
     * bucket=ENTITLED / type=ACCRUAL ledger row (actorEmail "system").
     * Runs in the future worker module; returns rows posted.
     * Employee/holiday lookups are cross-module TODOs (see leave.md).
     */
    int postLeaveAccruals(String tenantId, String today);

    /**
     * V16: expire aged carry-forward for the current leave year
     * (types with carryForwardExpiryMonths set). Once
     * {@code today >= leaveYearStart + expiryMonths}, the carry-forward into
     * the year that FIFO consumption (used + pending) has not absorbed is
     * written off as one EXPIRED ledger entry per balance row
     * (bucket=CARRY_FORWARD, type=EXPIRED, note {@code EXPIRED:CF:<year>},
     * actor "system"); balance computation subtracts it. Idempotent via the
     * note stamp. Returns entries written.
     */
    int expireCarryForward(String tenantId, String today);

    /**
     * Working days in [startDate, endDate] excluding weekly-off days
     * (0=Sun..6=Sat) and holidays - TS shared countLeaveDays; weeklyOffDays
     * null/invalid falls back to Sunday-only in impl normalization.
     */
    int countWorkingDays(
            String startDate, String endDate, List<String> holidayDates, List<Integer> weeklyOffDays);

    /**
     * V16 sandwich-aware leave-day count. Base = working days (not weekly-off,
     * not holiday). Under {@code sandwichPolicy} (NONE default = base only,
     * the pre-V16 behaviour), non-working days strictly between the first and
     * last working day of the range ("sandwiched") of an included category
     * (weekends for INCLUDE_WEEKENDS, holidays for INCLUDE_HOLIDAYS, both for
     * INCLUDE_BOTH) are added — per consecutive run, only when the run's
     * includable-day count does not exceed {@code sandwichMaxDays}
     * (null = uncapped). A day that is both a weekly-off and a holiday
     * classifies as a weekly-off. Returns whole days as BigDecimal.
     */
    BigDecimal countLeaveDays(
            String startDate, String endDate, List<String> holidayDates, List<Integer> weeklyOffDays,
            String sandwichPolicy, Integer sandwichMaxDays);
}
