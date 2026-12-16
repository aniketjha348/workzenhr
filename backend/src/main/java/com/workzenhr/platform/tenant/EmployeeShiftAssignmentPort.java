package com.workzenhr.platform.tenant;

/**
 * Employees-side hook for assigning a shift to an employee, so the attendance
 * module can write {@code Employee.shiftId} without importing the employees
 * module (ArchUnit: business-to-business imports forbidden; the {@code
 * employee} table is employees-owned). The adapter lives in employees
 * infrastructure and is an optional collaborator — callers may hold no
 * adapter.
 *
 * <p>The port is deliberately dependency-free (plain ids, no module types) so
 * {@code platform.tenant} stays foundation-only. The adapter owns the target
 * rules (tenant scoping, soft-deleted rows, live-vs-exited employees) and runs
 * under the caller's transaction, so the employee write commits or rolls back
 * with the shift assignment request.
 */
public interface EmployeeShiftAssignmentPort {

    /**
     * Writes the employee's explicit shift assignment.
     *
     * @param assignment primitive payload (tenant, employee, target shift);
     *                   a {@code null} {@code shiftId} clears the explicit
     *                   assignment so the tenant default applies again
     * @throws com.workzenhr.common.BusinessException with HTTP status {@code 404}
     *         when the employee does not exist in the tenant (unknown,
     *         soft-deleted, or foreign-tenant)
     * @throws com.workzenhr.common.BusinessException with HTTP status {@code 400}
     *         when the employee has already exited
     */
    void assignShift(EmployeeShiftAssignment assignment);

    /**
     * Primitive payload for a shift assignment.
     *
     * @param tenantId   server-derived tenant of the request
     * @param employeeId target employee id
     * @param shiftId    attendance-owned shift id, {@code null} clears
     */
    record EmployeeShiftAssignment(
            String tenantId,
            String employeeId,
            String shiftId) {
    }
}
