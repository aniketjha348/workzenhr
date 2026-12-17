package com.workzenhr.platform.tenant;

import java.time.LocalDate;

/**
 * Read-only overlap check owned by the leave module so other request modules
 * (e.g. Work From Home) can refuse date ranges that collide with the same
 * employee's pending or approved leave without importing the leave module
 * (ArchUnit: business-to-business imports forbidden). Adapter lives in leave
 * infrastructure and runs under the caller's transaction/tenant scope.
 */
public interface EmployeeLeaveOverlapPort {

    /** True when the employee has a PENDING or APPROVED leave request overlapping the inclusive range. */
    boolean hasActiveLeave(String tenantId, String employeeId, LocalDate from, LocalDate to);
}
