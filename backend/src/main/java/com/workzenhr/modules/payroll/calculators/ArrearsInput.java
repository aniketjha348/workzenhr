package com.workzenhr.modules.payroll.calculators;

import java.util.List;

/**
 * Aggregate arrears input for one employee: the past periods a backdated
 * salary revision still owes (one {@link ArrearsPeriodInput} per closed
 * period the revision was already effective for) plus the payout month the
 * resulting totals are destined for. The calculator sums the per-period
 * deltas; it does not decide payout-month tax treatment (see
 * {@link ArrearsCalculator} class notes — that remains a product decision).
 *
 * <p>{@code employeeId}/{@code payoutYear}/{@code payoutMonth} are carried
 * through to {@link ArrearsResult} for reporting/persistence convenience
 * and may be null. {@code periods} is defensively copied (null becomes an
 * empty list, yielding a zero result); null elements are rejected by the
 * copy. Ordering is preserved as supplied — callers should pass periods
 * chronologically.</p>
 */
public record ArrearsInput(
        String employeeId,
        Integer payoutYear,
        Integer payoutMonth,
        List<ArrearsPeriodInput> periods) {

    public ArrearsInput {
        periods = periods == null ? List.of() : List.copyOf(periods);
    }

    /** Single-period aggregate (payout context optional). */
    public static ArrearsInput single(String employeeId, Integer payoutYear, Integer payoutMonth,
                                      ArrearsPeriodInput period) {
        return new ArrearsInput(employeeId, payoutYear, payoutMonth,
                period == null ? List.of() : List.of(period));
    }

    /** Zero arrears for an employee (no periods supplied). */
    public static ArrearsInput empty(String employeeId, Integer payoutYear, Integer payoutMonth) {
        return new ArrearsInput(employeeId, payoutYear, payoutMonth, List.of());
    }
}
