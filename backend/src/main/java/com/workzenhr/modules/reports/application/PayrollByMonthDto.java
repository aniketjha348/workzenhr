package com.workzenhr.modules.reports.application;

import java.math.BigDecimal;

/** One APPROVED/PAID month of {@code PayrollReport.byMonth} (Prisma Decimal money). */
public record PayrollByMonthDto(int month, BigDecimal gross, BigDecimal deductions, BigDecimal net, long employees) {
}
