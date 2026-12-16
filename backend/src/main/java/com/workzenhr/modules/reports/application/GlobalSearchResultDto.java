package com.workzenhr.modules.reports.application;

import java.util.List;

/**
 * Port of {@code GlobalSearchResult} in {@code D:\hrms\src\modules\reports\types.ts}
 * (moved there from {@code @/lib/types}, Wave 23). All four sections are borrowed
 * read models — see {@code docs/modules/reports.md}.
 */
public record GlobalSearchResultDto(
        List<SearchEmployeeDto> employees,
        List<SearchAnnouncementDto> announcements,
        List<SearchDocumentDto> documents,
        List<SearchJobDto> jobs) {
}
