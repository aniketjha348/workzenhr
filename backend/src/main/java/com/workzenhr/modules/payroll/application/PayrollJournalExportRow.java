package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One flattened journal LINE for the date-range CSV export (slice V2),
 * with its header context denormalised so the CSV needs no joins. Exactly
 * the export's columns, in order. {@code runPeriod} is the source run's
 * {@code YYYY-MM} (null — an empty CSV cell — when the run is gone or its
 * period is unstamped). {@code timing} is normalised ({@code CASH} |
 * {@code ACCRUAL}; legacy unstamped journals read {@code CASH}).
 * {@code isReversal} marks mirror lines of an accrual reversal: summing
 * original and reversal lines together double-counts, so consumers filter
 * on this column (or re-export with {@code includeReversals=false}).
 */
public record PayrollJournalExportRow(LocalDate journalDate, String runPeriod, String narration,
                                      String accountCode, String accountName, BigDecimal debit,
                                      BigDecimal credit, String componentKey, String employeeId,
                                      String timing, boolean isReversal) {
}
