package com.workzenhr.modules.reports.application;

/** CSV export of a saved report plus the identifying fields the audit row needs. */
public record SavedReportExportDto(String id, String name, String csv) {
}
