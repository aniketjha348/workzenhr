package com.workzenhr.modules.payroll.application;

/** Create pay-group request (Wave R1). {@code isActive} null means active. */
public record PayrollPayGroupCreateRequest(String name, String criteriaType,
                                           String criteriaValue, Boolean isActive) {
}
