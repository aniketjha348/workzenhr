package com.workzenhr.modules.reports.application;

/**
 * One filter row of a custom report (issue #114). {@code value} is always a
 * string on the wire and parsed against the field type by the service;
 * {@code valueTo} is the upper bound for {@code BETWEEN}. Values are bound as
 * JDBC parameters, never interpolated into SQL.
 */
public record CustomReportFilter(String field, String operator, String value, String valueTo) {
}
