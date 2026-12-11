package com.workzenhr.modules.reports.application;

/** One global-search employee hit (max 6); {@code designationTitle} may be null. */
public record SearchEmployeeDto(String id, String name, String employeeCode, String designationTitle) {
}
