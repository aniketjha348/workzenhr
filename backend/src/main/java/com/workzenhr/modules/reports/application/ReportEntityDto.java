package com.workzenhr.modules.reports.application;

import java.util.List;

/** One queryable entity of the custom report builder with its field allowlist. */
public record ReportEntityDto(
        String key,
        String label,
        String description,
        List<ReportEntityFieldDto> fields) {
}
