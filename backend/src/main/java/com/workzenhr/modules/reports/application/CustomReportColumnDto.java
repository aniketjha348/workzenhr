package com.workzenhr.modules.reports.application;

/** Column metadata of a custom report result (key matches the row map key). */
public record CustomReportColumnDto(String key, String label, String type) {
}
