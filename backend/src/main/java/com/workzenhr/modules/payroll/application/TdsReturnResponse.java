package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;

/**
 * TDS return wire DTO. Task 13 (audit §7b H7+M5): the nested
 * {@code reconciliation} block mirrors the flat totals
 * ({@code deducteeTds}↔{@code totalTds}, {@code challanTds}↔
 * {@code totalDeposited}, {@code difference}) and adds the filing-row
 * counts the FE cards read. The flat components are unchanged (the CSV
 * controller + integration test depend on them); the 6-arg compat
 * constructor below delegates a null reconciliation.
 */
public record TdsReturnResponse(String financialYear, Integer quarter, BigDecimal totalTds, BigDecimal totalDeposited, BigDecimal difference, String format, Reconciliation reconciliation) {

    /**
     * Annexure-I reconciliation counts. {@code deductedRows} counts payslips
     * contributing a 24Q filing line (gross≠0 || tds≠0 — the 24Q skip rule);
     * {@code missingPanCount} counts those rows whose employee identity is
     * absent or carries a blank PAN (a format-invalid PAN is present, hence
     * NOT counted). Both counts are 0 when no tax-identity port is wired
     * (legacy constructor).
     */
    public record Reconciliation(BigDecimal deducteeTds, BigDecimal challanTds, BigDecimal difference,
                                 long missingPanCount, long deductedRows) {
    }

    /** Compat constructor (pre-reconciliation arity): {@code reconciliation} defaults to null. */
    public TdsReturnResponse(String financialYear, Integer quarter, BigDecimal totalTds, BigDecimal totalDeposited, BigDecimal difference, String format) {
        this(financialYear, quarter, totalTds, totalDeposited, difference, format, null);
    }
}
