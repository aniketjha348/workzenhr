package com.workzenhr.platform.tenant;

/**
 * Creates the first (owner) employee profile during workspace provisioning,
 * so a brand-new tenant's owner lands in a working employee record (and the
 * linked login can use ESS) instead of an empty workspace.
 *
 * <p>Lives in the tenant foundation: the provisioning adapter is
 * platformadmin-owned and must not import the employees module. The adapter
 * lives in employees infrastructure and runs inside the caller's transaction
 * (a failure rolls the whole workspace creation back).
 */
public interface OwnerEmployeePort {

    /** Facts returned after the owner profile is created (id the login is linked to). */
    record OwnerEmployeeFacts(String employeeId, String employeeCode, String displayName) {
    }

    /**
     * Creates the owner's employee record (ACTIVE, FULL_TIME, joined on
     * {@code joiningDateIso} or today) with the next {@code EMP-n} code.
     * Idempotent per tenant + email: an existing live employee with the same
     * email is returned instead of failing.
     */
    default OwnerEmployeeFacts provisionOwner(String tenantId, String email, String fullName,
                                              String joiningDateIso) {
        return provisionOwner(tenantId, email, fullName, joiningDateIso, null, null, null);
    }

    /**
     * Same as above, additionally placing the owner in the seeded org
     * defaults (department / designation / office location). Any id may be
     * {@code null}.
     */
    OwnerEmployeeFacts provisionOwner(String tenantId, String email, String fullName,
                                      String joiningDateIso, String departmentId,
                                      String designationId, String locationId);
}
