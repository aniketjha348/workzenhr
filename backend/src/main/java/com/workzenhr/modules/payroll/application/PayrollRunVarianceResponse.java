package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.util.List;

/**
 * Read-only variance report for one run against the previous comparable run
 * (same run type and pay-group scope, earlier period, not cancelled or
 * reversed) -- the pre-approval "what changed" view.
 *
 * <p>{@code previousRunId} is null when no earlier comparable run exists; in
 * that case every {@link Metric}'s previous/delta fields are null and only
 * the current values are meaningful. {@code employees} is the union of the
 * payslips on both runs, one row per employee, sorted by absolute net delta
 * (largest movement first). {@code change} is NEW (only in this run), LEFT
 * (only in the previous run), CHANGED (present in both with a different
 * gross or net) or UNCHANGED.
 */
public record PayrollRunVarianceResponse(
        String runId, Integer periodMonth, Integer periodYear, String runType, String payGroupId,
        String previousRunId, Integer previousPeriodMonth, Integer previousPeriodYear,
        Headcount headcount, Metric gross, Metric deductions, Metric net, Metric tds,
        Metric employerCost, List<EmployeeVariance> employees) {

    /** Headcount movement; previous/delta are null without a previous run. */
    public record Headcount(Integer current, Integer previous, Integer delta) {
        static Headcount of(Integer current, Integer previous) {
            Integer c = current == null ? 0 : current;
            if (previous == null) {
                return new Headcount(c, null, null);
            }
            return new Headcount(c, previous, c - previous);
        }
    }

    /** One money metric; previous/delta are null without a previous run. */
    public record Metric(BigDecimal current, BigDecimal previous, BigDecimal delta) {
        static Metric of(BigDecimal current, BigDecimal previous) {
            BigDecimal c = current == null ? BigDecimal.ZERO : current;
            if (previous == null) {
                return new Metric(c, null, null);
            }
            return new Metric(c, previous, c.subtract(previous));
        }
    }

    /** Per-employee movement between the two runs. */
    public record EmployeeVariance(String employeeId, String change,
                                   BigDecimal currentGross, BigDecimal previousGross, BigDecimal grossDelta,
                                   BigDecimal currentNet, BigDecimal previousNet, BigDecimal netDelta) {
    }
}
