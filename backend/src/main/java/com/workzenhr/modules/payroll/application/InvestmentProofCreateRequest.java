package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;

public record InvestmentProofCreateRequest(String employeeId, String financialYear, String section, String label, BigDecimal amount, String documentId) {
}
