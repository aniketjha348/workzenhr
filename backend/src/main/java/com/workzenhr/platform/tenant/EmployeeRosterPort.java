package com.workzenhr.platform.tenant;

import java.util.List;

/**
 * Read-only employee roster for modules that render the tenant's people
 * (attendance shift roster + per-shift assigned counts) without importing the
 * employees module (ArchUnit). Adapter lives in employees infrastructure;
 * tenant-scoped, soft-deleted rows excluded.
 */
public interface EmployeeRosterPort {

    /**
     * One roster member: display facts, department name and the legacy
     * explicit shift id ({@code Employee.shiftId}; null = tenant default).
     */
    record RosterMember(
            String employeeId,
            String name,
            String employeeCode,
            String departmentName,
            String shiftId) {
    }

    /** Live employees of the tenant in directory order; empty for a blank tenant. */
    List<RosterMember> roster(String tenantId);
}
