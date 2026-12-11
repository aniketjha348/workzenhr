package com.workzenhr.modules.payroll.application;

/** Wave AC: optional body for reversing a PAID payroll run. */
public record ReversePayrollRunRequest(String reason) {
}
