package com.workzenhr.platform.tenant;

import java.util.List;
import java.util.Optional;

/**
 * Read-only org dimensions of one employee for effective-dated shift
 * resolution (V13), so the attendance module can resolve DEPARTMENT /
 * LOCATION / DESIGNATION / legacy tiers on the punch path without importing
 * the employees module (ArchUnit: business-to-business imports forbidden).
 * Adapter lives in employees infrastructure. Pure JDK types only, so
 * {@code platform.tenant} stays foundation-only.
 *
 * <p>Every lookup is tenant-scoped and ignores soft-deleted rows: an absent,
 * cross-tenant, soft-deleted, or blank-id employee yields
 * {@link Optional#empty()} and the caller falls back to an employee-only
 * context. Employment status is not filtered: an EXITED employee keeps their
 * context so historical recomputes (auto check-out for a closed day) still
 * resolve group tiers; whether an employee may punch is a session concern,
 * not this port's.
 *
 * <p>{@code teamIds} honesty: no employee-to-team membership exists in the
 * model today ({@code Employee} carries no team link; {@code Team} carries
 * only {@code departmentId} and {@code leadEmployeeId} — a lead is not a
 * member — and there is no membership/join table), so adapters return
 * {@code List.of()}. The field is reserved so the resolver's TEAM tier
 * activates unchanged when a membership model lands. An empty list means
 * "unknown / no membership": the tier is skipped, never guessed.
 *
 * <p>{@code locationId} is {@code Employee.locationId} (the OfficeLocation
 * FK-by-id); the free-text {@code workLocation} display string is
 * deliberately not mapped — it is not an id and must never feed the
 * LOCATION tier. {@code legacyShiftId} is {@code Employee.shiftId}. Any
 * other dimension may be {@code null} (unset on the employee row); its tier
 * is then skipped.
 */
public interface EmployeeShiftContextPort {

    /**
     * Org dimensions of one employee as plain ids.
     *
     * @param employeeId    id of the employee row the facts came from
     *                      (consumers key the EMPLOYEE tier on the id they
     *                      asked for, not on this echo)
     * @param departmentId  {@code Employee.departmentId}, may be null
     * @param teamIds       team memberships; always empty today (see type doc)
     * @param locationId    {@code Employee.locationId} (OfficeLocation FK), may be null
     * @param designationId {@code Employee.designationId}, may be null
     * @param legacyShiftId {@code Employee.shiftId}, may be null
     */
    record EmployeeShiftContext(
            String employeeId,
            String departmentId,
            List<String> teamIds,
            String locationId,
            String designationId,
            String legacyShiftId) {

        public EmployeeShiftContext {
            teamIds = teamIds == null ? List.of() : List.copyOf(teamIds);
        }
    }

    /** Org dimensions for one live employee of the tenant, empty when absent/cross-tenant/deleted. */
    Optional<EmployeeShiftContext> fetch(String tenantId, String employeeId);
}
