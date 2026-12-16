package com.workzenhr.modules.payroll.application;

/** Patch pay-group request (Wave R1): only non-null fields are applied. */
public record PayrollPayGroupPatchRequest(String name, String criteriaType,
                                          String criteriaValue, Boolean isActive) {
}
