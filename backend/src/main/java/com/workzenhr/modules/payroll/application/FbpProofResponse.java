package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One employee FBP proof (V28). {@code componentKey}/{@code category} are
 * enriched from the live salary component (null when it was deleted);
 * {@code allocatedMonthly} is the employee's full-month allocation for the
 * same plan/component/FY when one exists (a client-side cap hint at review
 * time; the server stays authoritative). Amounts are full-month.
 * {@code submittedBy}/{@code reviewedBy} are actor emails.
 */
public record FbpProofResponse(String id, String employeeId, String planId, String componentId,
                               String componentKey, String category, String financialYear,
                               BigDecimal claimedAmount, BigDecimal approvedAmount,
                               BigDecimal allocatedMonthly, String status, String reviewNote,
                               String submittedBy, String reviewedBy, LocalDateTime reviewedAt,
                               LocalDateTime createdAt, LocalDateTime updatedAt) {
}
