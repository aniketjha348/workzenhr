package com.workzenhr.platform.tenant;

import java.util.Optional;

/**
 * Employees-owned operations the exit lifecycle needs (status transitions,
 * employee events, facts). The lifecycle module owns the exit rules; it must
 * not import the employees module, so this foundation port carries the
 * employee-side effects. The adapter lives in the employees module.
 *
 * <p>Every method is tenant-scoped and only touches a live employee whose
 * {@code tenantId} matches; a cross-tenant or soft-deleted id is a no-op
 * ({@code false}/empty).
 */
public interface EmployeeExitPort {

    /** Employee facts for the exit flows, or empty when the employee is not live in the tenant. */
    Optional<ExitEmployeeFacts> findEmployee(String tenantId, String employeeId);

    /** Initiate: employee status becomes NOTICE_PERIOD with {@code exitDate = lastWorkingDate}. */
    boolean markNoticePeriod(String tenantId, String employeeId, String lastWorkingDate);

    /** Cancel: restore the pre-exit status ({@link ExitEmployeeFacts#restoreStatus()}) and clear exitDate. */
    boolean restoreAfterCancel(String tenantId, String employeeId, String status);

    /** Settle: employee status becomes EXITED, exitDate stamped, linked login sessions revoked. */
    boolean markExited(String tenantId, String employeeId, String lastWorkingDate);

    /** Appends one employee event (never throws for a missing employee). */
    void appendEvent(String tenantId, String employeeId, String type, String detail, String actorEmail);
}
