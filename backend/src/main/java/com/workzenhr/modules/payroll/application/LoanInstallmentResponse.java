package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record LoanInstallmentResponse(String id, Integer periodMonth, Integer periodYear, BigDecimal principalPortion, BigDecimal interestPortion, BigDecimal amount, String status, String payrollRunId, LocalDateTime recoveredAt) {
}
