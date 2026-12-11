package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record EmployeeLoanResponse(String id, String employeeId, String kind, BigDecimal principal, BigDecimal interestRate, BigDecimal emiAmount, Integer tenureMonths, LocalDate startDate, BigDecimal outstandingPrincipal, String status, String reason, String createdByEmail, String approvedByEmail, LocalDateTime approvedAt, LocalDateTime closedAt, LocalDateTime createdAt, BigDecimal recoveredAmount, Integer installmentCount, Integer pendingCount) {
}
