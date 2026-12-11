package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record SalaryStructureResponse(String id, String employeeId, BigDecimal basicMonthly, BigDecimal hraMonthly, BigDecimal otherAllowancesMonthly, BigDecimal variablePayMonthly, LocalDate effectiveFrom, String note, LocalDateTime createdAt, String templateId, BigDecimal ctcMonthly, Integer divisorWorkingDays) {
}
