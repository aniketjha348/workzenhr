package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Contractor payslip read shape (Wave R4; amounts frozen at generation
 * time). Served by the tenant reads ({@code GET /contractors/{id}/payslips},
 * {@code GET /contractors/runs/{runId}/contractor-payslips}) and the public
 * portal self-view ({@code GET /api/v1/public/contractors/payslips}) since
 * Wave S2 — all three return this shape so clients list consistently.
 */
public record ContractorPayslipResponse(
        String id,
        String contractorId,
        String payrollRunId,
        Integer periodYear,
        Integer periodMonth,
        BigDecimal gross,
        BigDecimal tds,
        BigDecimal tdsRateApplied,
        BigDecimal pfEmployee,
        BigDecimal esiEmployee,
        BigDecimal totalDeductions,
        BigDecimal net,
        BigDecimal employerPf,
        BigDecimal employerEsi,
        BigDecimal edli,
        String paymentStatus,
        LocalDate paidDate,
        LocalDateTime createdAt) {
}
