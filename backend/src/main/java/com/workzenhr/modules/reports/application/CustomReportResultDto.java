package com.workzenhr.modules.reports.application;

import java.util.List;
import java.util.Map;

/**
 * Result of running a custom report (issue #114).
 *
 * <p>{@code truncated} means the hard row cap was hit: the frontend must not
 * offer a "complete" export of it (the export contract requires the complete
 * filtered dataset). {@code suppressedGroups}/{@code privacyNotice} report
 * small-cohort masking on grouped aggregates: groups below the threshold are
 * collapsed into one row whose label and aggregate are hidden.
 */
public record CustomReportResultDto(
        List<CustomReportColumnDto> columns,
        List<Map<String, Object>> rows,
        int totalRows,
        boolean grouped,
        int suppressedGroups,
        String privacyNotice,
        boolean truncated) {
}
