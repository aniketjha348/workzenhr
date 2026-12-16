package com.workzenhr.platform.tenant;

import java.util.Map;

/**
 * Employee tax-identity facts (name + PAN) needed by payroll's statutory
 * exports (24Q-shaped file), which must not import the employees module
 * (ArchUnit boundary). Adapter lives in employees infrastructure; every
 * lookup is tenant-scoped and ignores soft-deleted rows.
 *
 * <p><b>Trust boundary:</b> PAN is returned at full value (unlike the
 * presence-only booleans on {@link EmployeePayrollProfilePort}) because a
 * 24Q deductee line needs the real identifier, exactly like the UAN the
 * ECR export consumes. The sole consumer is the payroll module's
 * {@code payroll:read_all}-gated export; nothing here is logged or
 * surfaced to lower-privilege callers.</p>
 */
public interface EmployeeTaxIdentityPort {

    /**
     * @param employeeId  employee id (the map key too)
     * @param fullName    display name joined from first/last name (nullable)
     * @param pan         income-tax PAN (nullable; upper-case at export time)
     * @param dateOfBirth employee date of birth, {@code YYYY-MM-DD} (nullable;
     *                    drives Form 16 senior-citizen flags)
     */
    record TaxIdentity(String employeeId, String fullName, String pan, String dateOfBirth) {

        /** Backward-compatible constructor: date of birth unknown (null). */
        public TaxIdentity(String employeeId, String fullName, String pan) {
            this(employeeId, fullName, pan, null);
        }
    }

    /** Identities for the given employees (missing ids are simply absent from the map). */
    Map<String, TaxIdentity> identitiesById(String tenantId, Iterable<String> employeeIds);
}
