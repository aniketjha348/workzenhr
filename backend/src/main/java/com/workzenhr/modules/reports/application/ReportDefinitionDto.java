package com.workzenhr.modules.reports.application;

import java.util.List;

/**
 * One entry of the report library catalog (issue #114). {@code parameters}
 * declares what the report actually accepts so the shared parameter bar never
 * renders a control the backend ignores: {@code period} (from/to),
 * {@code year}, {@code population} (department/location/employment type).
 * {@code custom} marks the builder entry; fixed reports carry their real
 * backend permission.
 */
public record ReportDefinitionDto(
        String key,
        String label,
        String description,
        String category,
        String permission,
        boolean custom,
        boolean exportable,
        List<String> parameters) {
}
