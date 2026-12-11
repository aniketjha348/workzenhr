package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * @param timing posting basis {@code CASH} | {@code ACCRUAL} (V29 additive;
 *               journals posted before V29 read CASH)
 * @param reversesJournalId U2/V31: id of the accrual original this journal
 *               reverses, or {@code null} for an original journal
 * @param isReversal U2 derived flag: {@code reversesJournalId != null}
 *               (normalised by the compact constructor so the pair can
 *               never contradict itself)
 * @param reversal V2 additive summary of this journal's accrual reversal
 *               (id/date/narration/totals), present only when a reversal
 *               exists AND the caller asked for it
 *               ({@code includeReversal}); {@code null} otherwise — and
 *               always {@code null} on a reversal's own response and on
 *               generate/reverse responses, so pre-V2 consumers are
 *               unaffected (one extra, usually-null field)
 */
public record PayrollJournalResponse(String id, String payrollRunId, LocalDate journalDate,
                                     String narration, BigDecimal totalDebit, BigDecimal totalCredit,
                                     String createdBy, String status, String timing,
                                     LocalDateTime createdAt,
                                     List<PayrollJournalLineResponse> lines,
                                     String reversesJournalId, boolean isReversal,
                                     PayrollJournalReversalResponse reversal) {

    public PayrollJournalResponse {
        isReversal = reversesJournalId != null;
    }

    /** Pre-U2 shape (no reversal fields): original journal, never a reversal. */
    public PayrollJournalResponse(String id, String payrollRunId, LocalDate journalDate,
                                  String narration, BigDecimal totalDebit, BigDecimal totalCredit,
                                  String createdBy, String status, String timing,
                                  LocalDateTime createdAt,
                                  List<PayrollJournalLineResponse> lines) {
        this(id, payrollRunId, journalDate, narration, totalDebit, totalCredit, createdBy,
                status, timing, createdAt, lines, null, false, null);
    }

    /** U2 shape (reversal link, no V2 nested summary). */
    public PayrollJournalResponse(String id, String payrollRunId, LocalDate journalDate,
                                  String narration, BigDecimal totalDebit, BigDecimal totalCredit,
                                  String createdBy, String status, String timing,
                                  LocalDateTime createdAt,
                                  List<PayrollJournalLineResponse> lines,
                                  String reversesJournalId, boolean isReversal) {
        this(id, payrollRunId, journalDate, narration, totalDebit, totalCredit, createdBy,
                status, timing, createdAt, lines, reversesJournalId, isReversal, null);
    }
}
