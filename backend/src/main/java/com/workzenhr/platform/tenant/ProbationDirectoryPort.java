package com.workzenhr.platform.tenant;

import java.time.Instant;
import java.util.List;

/**
 * Employees-owned probation projection and confirmation transition.
 *
 * <p>Probation has no table of its own: it is a view over the employees
 * module's {@code Employee} rows ({@code employmentStatus = PROBATION},
 * {@code probationMonths}, {@code joiningDate}, {@code confirmedAt}). The
 * lifecycle module owns the business rules (end-date projection, error
 * codes, audit, notification) but must not import the employees module, so
 * this foundation port carries the two operations it needs. The adapter
 * lives in the employees module (same precedent as
 * {@code AttendanceLopPort} / {@code TenantSeatUsagePort}).
 */
public interface ProbationDirectoryPort {

    /** Live employees of the tenant whose employment status is {@code PROBATION}. */
    List<ProbationCandidate> findOnProbation(String tenantId);

    /**
     * Status-guarded {@code PROBATION -> ACTIVE} claim: only a row that is
     * still on probation is updated, so two concurrent confirmations cannot
     * both apply (the loser reports {@link ProbationConfirmOutcome#NOT_ON_PROBATION}).
     * On success the adapter stamps {@code confirmedAt} and appends the
     * employee {@code STATUS_CHANGE} event in the caller's transaction.
     *
     * @param tenantId    server-derived tenant id
     * @param employeeId  employee to confirm
     * @param confirmedAt confirmation instant (effective date or now)
     * @param detail      employee-event detail text
     * @param actorEmail  actor recorded on the employee event
     */
    ProbationConfirmResult confirmProbation(String tenantId, String employeeId,
                                            Instant confirmedAt, String detail, String actorEmail);
}
