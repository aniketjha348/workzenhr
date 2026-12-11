package com.workzenhr.modules.payroll.application;

import java.util.Locale;

/**
 * Payroll GL journal posting basis (slice T10).
 *
 * <ul>
 *   <li>{@link #CASH} — cash basis: the journal is dated on the run's
 *       {@code paidAt} date (fallback: generation date). This is the
 *       pre-T10 behaviour and the basis the mark-paid hook always posts.</li>
 *   <li>{@link #ACCRUAL} — accrual basis: the journal is dated the last
 *       day of the run's period month, recognising the payroll cost in
 *       the period the work was performed.</li>
 * </ul>
 *
 * <p>Persisted on {@code payroll_journal.timing} (V29 CHECK CASH/ACCRUAL);
 * pre-V29 journals read CASH via the column DEFAULT.
 */
public enum JournalTiming {
    CASH,
    ACCRUAL;

    /**
     * Parses a query-param value (case-insensitive, trimmed).
     *
     * @throws IllegalArgumentException when blank or not CASH/ACCRUAL —
     *                                  callers map this to a stable 400
     */
    public static JournalTiming parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Timing is required; use CASH or ACCRUAL.");
        }
        return valueOf(raw.trim().toUpperCase(Locale.ROOT));
    }
}
