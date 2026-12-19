package com.workzenhr.platform.tenant;

import java.util.Map;
import java.util.Optional;

/**
 * Read-only employee display directory for modules that must render employee
 * names/codes without importing the employees module (ArchUnit:
 * business-to-business imports forbidden). Adapter lives in employees
 * infrastructure. All lookups are tenant-scoped and ignore soft-deleted rows.
 */
public interface EmployeeDirectoryPort {

    /** Display facts for one employee (name + code), empty when absent/deleted/cross-tenant. */
    record EmployeeSummary(String id, String displayName, String employeeCode) {
    }

    /** Display facts for the given employee ids (missing ids simply absent from the map). */
    Map<String, EmployeeSummary> summariesById(String tenantId, Iterable<String> employeeIds);

    /**
     * True when {@code employeeId} belongs to a live (non-deleted) employee of
     * the tenant. Used to re-validate supplied employee ids at write time
     * (deleted, stale and cross-tenant ids are rejected).
     */
    default boolean isLiveEmployee(String tenantId, String employeeId) {
        return employeeId != null && !employeeId.isBlank()
                && summariesById(tenantId, java.util.List.of(employeeId)).containsKey(employeeId);
    }

    /**
     * True when {@code employeeId} belongs to a live employee of the tenant who
     * has not exited (employment status is not EXITED). Used to validate
     * reviewers/raters at write time.
     */
    default boolean isActiveEmployee(String tenantId, String employeeId) {
        return isLiveEmployee(tenantId, employeeId);
    }

    /**
     * Display facts for every live (non-deleted) employee of the tenant, in
     * directory order. Default empty for adapters that predate this lookup.
     */
    default java.util.List<EmployeeSummary> listSummaries(String tenantId) {
        return java.util.List.of();
    }

    /**
     * Live, non-EXITED employee count for a tenant — the billable seat usage
     * (soft-deleted and EXITED rows excluded). Also used for management stats.
     */
    long countActiveEmployees(String tenantId);

    /**
     * Department id an employee belongs to (tenant-scoped, soft-deleted rows
     * excluded), empty when the employee is absent or unassigned. Used by
     * request routes to match department-scoped approval criteria.
     */
    default Optional<String> departmentIdOf(String tenantId, String employeeId) {
        return Optional.empty();
    }

    /** Department display name, empty when absent/deleted/cross-tenant. */
    Optional<String> departmentName(String tenantId, String departmentId);

    /**
     * Org dimensions used to evaluate a custom audience
     * ({@code DEPARTMENT} / {@code LOCATION} / {@code DESIGNATION} targets).
     * Every field is nullable when the employee is unassigned. Adapters that
     * predate custom audiences return empty (targets then match nobody).
     */
    record AudienceFacts(String departmentId, String locationId, String designationId) {
    }

    /** Org dimensions of one live employee; empty when absent/deleted/cross-tenant. */
    default Optional<AudienceFacts> audienceFacts(String tenantId, String employeeId) {
        return Optional.empty();
    }

    /**
     * Ids of the employees who report directly to {@code managerEmployeeId}
     * (tenant-scoped, soft-deleted rows excluded). Used by "team" scopes in
     * other modules; empty when the manager has no direct reports.
     */
    java.util.List<String> directReportIds(String tenantId, String managerEmployeeId);

    /**
     * One upcoming birthday or work anniversary for the engagement feed.
     * {@code kind} is BIRTHDAY or ANNIVERSARY, {@code date} is YYYY-MM-DD and
     * {@code count} is the age being turned or years completed.
     */
    record EmployeeGreeting(String employeeId, String displayName, String kind, String date,
                            int count, boolean today) {
    }

    /**
     * Birthdays and work anniversaries inside the next {@code windowDays}
     * (inclusive of today), sorted by date. Default empty for adapters that
     * predate greeting cards; exited and soft-deleted employees are excluded.
     */
    default java.util.List<EmployeeGreeting> upcomingGreetings(String tenantId, java.time.LocalDate today,
                                                               int windowDays) {
        return java.util.List.of();
    }
}
