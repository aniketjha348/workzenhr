package com.workzenhr.platform.tenant;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Read-only view of finalized payroll periods for modules that must warn
 * before editing money-affecting records (attendance corrections, issue #109).
 * Payroll owns {@code payroll_runs}; attendance never imports it (ArchUnit).
 *
 * <p>A period counts as locked when a payroll run for it is APPROVED, PAID or
 * LOCKED. DRAFT/CANCELLED/REVERSED runs do not lock attendance: the first is
 * still work in progress and the others no longer hold money. Enforcement is
 * a UI warning here; a hard server-side block stays with the payroll lock
 * work tracked separately.
 */
public interface PayrollPeriodLockPort {

    /** One locking payroll run; {@code payGroupId} is null for a whole-tenant run. */
    record PeriodLock(
            int periodMonth,
            int periodYear,
            String status,
            LocalDateTime lockedAt,
            String payGroupId) {
    }

    /** Locking runs for the months overlapping [from, to]; empty for a blank tenant/range. */
    List<PeriodLock> locksBetween(String tenantId, LocalDate from, LocalDate to);

    /** True when any locking run covers the given date's month. */
    default boolean isLocked(String tenantId, LocalDate date) {
        if (date == null) {
            return false;
        }
        List<PeriodLock> locks = locksBetween(tenantId, date, date);
        return locks != null && locks.stream().anyMatch(lock ->
                lock != null && lock.periodYear() == date.getYear()
                        && lock.periodMonth() == date.getMonthValue());
    }
}
