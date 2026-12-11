package com.workzenhr.modules.reports.application;

/**
 * Name/count row shared by {@code HeadcountReport.byDepartment} and the overview
 * {@code deptDistribution}. Department names are borrowed data (employees/org
 * module) — see {@code docs/modules/reports.md}.
 */
public record DepartmentCountDto(String name, long count) {
}
