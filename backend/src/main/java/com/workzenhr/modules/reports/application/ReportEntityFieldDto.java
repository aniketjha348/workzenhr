package com.workzenhr.modules.reports.application;

import java.util.List;

/**
 * One allowlisted field of a builder entity (issue #114). The flags are what
 * the backend actually enforces when a definition is validated, so the UI
 * can only offer legal choices. {@code aggregates} lists the aggregate
 * functions this field supports (empty = none; the UI still offers COUNT).
 */
public record ReportEntityFieldDto(
        String key,
        String label,
        String type,
        boolean filterable,
        boolean groupable,
        List<String> aggregates) {
}
