package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record InvestmentProofResponse(String id, String employeeId, String taxProfileId, String financialYear, String section, String label, BigDecimal amount, String documentId, String status, String createdByEmail, String reviewedByEmail, LocalDateTime reviewedAt, String reviewNote, LocalDateTime createdAt, LocalDateTime updatedAt) {
}
