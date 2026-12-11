package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDate;

public record LoanCreateRequest(String employeeId, String kind, BigDecimal principal, BigDecimal interestRate, Integer tenureMonths, BigDecimal emiAmount, LocalDate startDate, String reason) {
}
