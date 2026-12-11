package com.workzenhr.platform.tenant;

import java.util.List;

/**
 * Foundation port for the workflow engine's {@code FIELD_UPDATE} action
 * (V26), so the notifications-owned engine can mutate one org-assignment
 * field of an employee record without importing the employees module
 * (ArchUnit: business-to-business imports forbidden). The adapter lives in
 * {@code modules/employees/infrastructure} and is employees-owned.
 *
 * <p>Contract:
 * <ul>
 *   <li>Only the four org-assignment fields in {@link #ALLOWED_FIELDS}
 *       ({@code departmentId}, {@code designationId}, {@code managerId},
 *       {@code locationId}) may be updated. Anything else — salary, status,
 *       bank, personal fields — is rejected by result, never silently
 *       applied: workflow rules are tenant configuration reviewed by
 *       {@code settings:manage} holders, not a back-door employee editor,
 *       and status/salary flips carry login-rank and permission gates in
 *       the employee service that a rules engine must not bypass.</li>
 *   <li>{@code value} is the new raw id for the field and must be non-blank
 *       (clearing a field to null is deliberately NOT supported by this
 *       port: a substitution that resolves blank must fail the action, not
 *       silently clear an org assignment). The referenced
 *       department/designation/manager/location must exist as a live row
 *       of the same tenant; a manager value must not be the employee
 *       themself and must not create a reporting cycle — the same
 *       reference rules {@code EmployeeServiceImpl.patchEmployee}
 *       enforces for these fields.</li>
 *   <li>On a real change the adapter stamps {@code employee.updated_at}
 *       and appends the same audit rows the patch path writes: one
 *       effective-dated {@code employee_history} row for the changed
 *       field and, for department/designation/manager moves, the
 *       {@code PROMOTION} employee event. Writing the same value is a
 *       successful no-op (no history/event rows), mirroring patch.</li>
 *   <li>Validation failures are returned, not thrown
 *       ({@link UpdateResult#success()} false with a payload-free detail
 *       reason), so the engine can record a per-action failure and keep
 *       sibling actions running. Genuine infrastructure failures
 *       (repository exceptions) may still propagate as
 *       {@link RuntimeException}; the engine isolates those per action
 *       too.</li>
 *   <li>{@code actorEmail} is the identity recorded as
 *       {@code changed_by} / event actor. It is nullable: {@code null} or
 *       blank means a system-initiated update (the workflow engine has no
 *       human actor), which the adapter records with its documented
 *       system marker instead of inventing a person.</li>
 *   <li>Called inside the evaluating worker's transaction (the async
 *       drain), so the employee change, its history/event rows and the
 *       {@code workflow_execution} audit row commit or retry together.
 *       Never called inside a producer transaction any more — producers
 *       only enqueue (see {@link WorkflowTriggerPort}).</li>
 * </ul>
 *
 * <p>The port is deliberately dependency-free (plain strings, no module
 * types) so {@code platform.tenant} stays foundation-only.
 */
public interface EmployeeFieldUpdatePort {

    /** The only employee fields a workflow rule may update (canonical ids). */
    List<String> ALLOWED_FIELDS = List.of(
            "departmentId", "designationId", "managerId", "locationId");

    /**
     * Outcome of one field update.
     *
     * @param success whether the field was applied (or already held the
     *                requested value)
     * @param detail  payload-free reason on failure (result names only —
     *                never the submitted value or employee id); empty on
     *                success
     */
    record UpdateResult(boolean success, String detail) {

        public UpdateResult {
            detail = detail == null ? "" : detail.trim();
        }

        /** The field now holds the requested value. */
        public static UpdateResult ok() {
            return new UpdateResult(true, "");
        }

        /** The field was not changed; {@code detail} says why (no payload values). */
        public static UpdateResult failed(String detail) {
            return new UpdateResult(false, detail == null ? "field update rejected" : detail);
        }
    }

    /**
     * Sets one allowed org-assignment field of one employee to {@code value}.
     *
     * @param tenantId   server-derived tenant of the employee record
     * @param employeeId live employee of {@code tenantId} to update
     * @param field      one of {@link #ALLOWED_FIELDS}
     * @param value      new raw id for the field (non-blank)
     * @param actorEmail identity recorded on history/event rows, or
     *                   {@code null}/blank for a system-initiated update
     * @return applied (or already-current) vs rejected, with a reason
     */
    UpdateResult updateField(String tenantId, String employeeId, String field,
                             String value, String actorEmail);
}
