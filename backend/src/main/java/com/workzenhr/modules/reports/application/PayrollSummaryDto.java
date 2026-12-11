package com.workzenhr.modules.reports.application;

import java.math.BigDecimal;

/** {@code PayrollReport.summary} over the requested year's APPROVED/PAID runs. */
public record PayrollSummaryDto(BigDecimal totalNetYtd, BigDecimal avgMonthly, long runs) {
}
