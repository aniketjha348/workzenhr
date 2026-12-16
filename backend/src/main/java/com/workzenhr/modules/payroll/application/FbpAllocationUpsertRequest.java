package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;

/** HR-side allocation write: one employee's full-month choice for one plan head in one FY (upserted). */
public record FbpAllocationUpsertRequest(String employeeId, String componentId, BigDecimal monthlyAmount, String financialYear) {
}
