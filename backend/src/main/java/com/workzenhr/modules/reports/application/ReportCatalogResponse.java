package com.workzenhr.modules.reports.application;

import java.util.List;

/**
 * The categorized report library (issue #114). Categories only contain
 * reports that really exist; {@code note} states where the remaining module
 * packs are, so the UI never renders placeholder reports.
 */
public record ReportCatalogResponse(List<ReportCategoryDto> categories, String note) {
}
