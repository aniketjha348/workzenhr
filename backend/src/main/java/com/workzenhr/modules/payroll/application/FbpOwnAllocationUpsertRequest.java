package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;

/**
 * ESS self-service allocation write. There is deliberately no employeeId
 * field: the employee is always the signed-in session's linked employee
 * (the tax-declaration pattern), so nobody can file a choice for another
 * employee through this shape.
 */
public record FbpOwnAllocationUpsertRequest(String planId, String componentId, BigDecimal monthlyAmount, String financialYear) {
}
