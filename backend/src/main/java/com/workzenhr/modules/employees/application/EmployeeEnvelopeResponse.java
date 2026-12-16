package com.workzenhr.modules.employees.application;

/** TS routes return {@code ok({ employee })} for create/patch/status/delete/restore. */
public record EmployeeEnvelopeResponse(EmployeeDTO employee) {
}
