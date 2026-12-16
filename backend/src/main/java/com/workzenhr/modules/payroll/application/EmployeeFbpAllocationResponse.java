package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record EmployeeFbpAllocationResponse(String id, String employeeId, String planId, String componentId,
                                            BigDecimal monthlyAmount, String financialYear,
                                            LocalDateTime createdAt, LocalDateTime updatedAt) {
}
