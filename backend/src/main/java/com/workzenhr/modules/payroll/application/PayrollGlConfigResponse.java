package com.workzenhr.modules.payroll.application;

/**
 * Effective tenant payroll GL configuration (slice T10). When no
 * {@code payroll_gl_config} row is stored yet, GET returns the builder
 * defaults ({@code SALARY_PAYABLE_NET} / "Salary payable (net)" /
 * {@code accrualDefault=false}) so clients can prefill the settings form
 * with the values generation would actually use.
 *
 * @param accrualDefault true when journal generation without an explicit
 *                       {@code ?timing=} posts ACCRUAL basis
 */
public record PayrollGlConfigResponse(String clearingAccountCode, String clearingAccountName,
                                      boolean accrualDefault) {
}
