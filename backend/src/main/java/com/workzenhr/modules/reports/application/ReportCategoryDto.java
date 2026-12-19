package com.workzenhr.modules.reports.application;

import java.util.List;

/** A named group of report definitions in the library (issue #114). */
public record ReportCategoryDto(String key, String label, List<ReportDefinitionDto> reports) {
}
