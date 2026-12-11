package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * V2 additive summary of a run's ACCRUAL reversal (slice U2/V31), nested on
 * {@link PayrollJournalResponse#reversal()} so a reader of the ORIGINAL
 * journal can see that (and when) it was reversed without a second call.
 * Null on the original's response when no reversal exists or the caller
 * passed {@code includeReversal=false}; the reversal's own lines are not
 * embedded here (they mirror the original's — see the export endpoints for
 * the line-level view).
 *
 * @param id             the reversal journal's id ({@code reversesJournalId} of it = the original's id)
 * @param journalDate    reversal posting date (original accrual date + 1 day)
 * @param narration      reversal narration (original text + " — Reversal of …")
 * @param totalDebit     reversal total debit (equals the original's total credit)
 * @param totalCredit    reversal total credit (equals the original's total debit)
 */
public record PayrollJournalReversalResponse(String id, LocalDate journalDate, String narration,
                                             BigDecimal totalDebit, BigDecimal totalCredit) {
}
