package com.workzenhr.modules.reports.application;

/** One row of {@code AttritionReport.byDepartment} (all-time exits per department). */
public record AttritionByDepartmentDto(String name, long exits) {
}
