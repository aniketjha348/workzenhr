package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Tax-profiles tab payload ({@code GET /tax-profiles}): one enriched row per
 * employee (Annexure II shape the frontend renders) plus the tab totals.
 * Rows are sorted by employee code.
 */
public record TaxProfileListResponse(String financialYear, List<TaxProfileListRow> rows, TaxProfileTotals totals) {

    /** One employee row: identity + FY payslip aggregates + profile fields. */
    public record TaxProfileListRow(
            String employeeId,
            String employeeCode,
            String employeeName,
            String pan,
            String dateOfBirth,
            boolean hasProfile,
            String regime,
            BigDecimal grossSalary,
            BigDecimal basic,
            BigDecimal hra,
            BigDecimal allowances,
            BigDecimal pfEmployee,
            BigDecimal professionalTax,
            BigDecimal tdsDeducted,
            BigDecimal rentPaidAnnual,
            Boolean metroCity,
            BigDecimal priorEmployerIncome,
            BigDecimal priorEmployerTds,
            BigDecimal otherIncome,
            BigDecimal housePropertyLoss,
            Map<String, BigDecimal> declarations,
            List<String> flags,
            String declarationStatus,
            LocalDateTime submittedAt,
            String submittedByEmail,
            String reviewedByEmail,
            LocalDateTime reviewedAt,
            String reviewNote,
            Integer proofCount) {
    }

    /** Tab stat cards. */
    public record TaxProfileTotals(long employees, long withProfile, BigDecimal gross, BigDecimal tds, long flagged) {
    }
}
