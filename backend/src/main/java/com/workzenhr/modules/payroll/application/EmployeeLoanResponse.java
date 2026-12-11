package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Employee loan wire DTO. Task 13 (audit §7b H3): {@code employeeName} /
 * {@code employeeCode} appended at the end (batch profile lookup by the
 * service; null when no profile row exists — the FE types are nullable).
 * The 19-arg compat constructor below delegates nulls so pre-existing call
 * sites keep compiling.
 */
public record EmployeeLoanResponse(String id, String employeeId, String kind, BigDecimal principal, BigDecimal interestRate, BigDecimal emiAmount, Integer tenureMonths, LocalDate startDate, BigDecimal outstandingPrincipal, String status, String reason, String createdByEmail, String approvedByEmail, LocalDateTime approvedAt, LocalDateTime closedAt, LocalDateTime createdAt, BigDecimal recoveredAmount, Integer installmentCount, Integer pendingCount, String employeeName, String employeeCode) {

    /** Compat constructor (pre-enrichment arity): name/code default to null. */
    public EmployeeLoanResponse(String id, String employeeId, String kind, BigDecimal principal, BigDecimal interestRate, BigDecimal emiAmount, Integer tenureMonths, LocalDate startDate, BigDecimal outstandingPrincipal, String status, String reason, String createdByEmail, String approvedByEmail, LocalDateTime approvedAt, LocalDateTime closedAt, LocalDateTime createdAt, BigDecimal recoveredAmount, Integer installmentCount, Integer pendingCount) {
        this(id, employeeId, kind, principal, interestRate, emiAmount, tenureMonths, startDate, outstandingPrincipal, status, reason, createdByEmail, approvedByEmail, approvedAt, closedAt, createdAt, recoveredAmount, installmentCount, pendingCount, null, null);
    }
}
