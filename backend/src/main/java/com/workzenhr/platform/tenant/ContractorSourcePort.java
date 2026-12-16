package com.workzenhr.platform.tenant;

import java.util.Optional;

/**
 * Employee facts payroll needs to create a contractor FROM an existing
 * employee record (Wave U3, internal People-sync-lite), without payroll
 * importing the employees module (ArchUnit boundary). Adapter lives in
 * employees infrastructure; every lookup is tenant-scoped and ignores
 * soft-deleted rows.
 *
 * <p><b>Sensitive-field handling:</b> unlike
 * {@link EmployeePayrollProfilePort} (presence-only bank facts), this port
 * deliberately carries FULL values — PAN, UAN, ESI number and the full
 * bank account number — because the consumer persists them as the new
 * contractor's disbursement/statutory identity. That is the same trust
 * level as the employee record itself inside the tenant boundary: the
 * sole intended consumer is payroll's {@code payroll:process}-gated
 * from-employee create, and the values must never be serialised back out
 * ({@code ContractorResponse} exposes only the derived bank last-4).
 * Implementations must not log the facts record.</p>
 *
 * @see #fetch(String, String)
 */
public interface ContractorSourcePort {

    /**
     * @param fullName          display name joined from first/last name (nullable)
     * @param email             employee email (nullable)
     * @param phone             employee phone (nullable)
     * @param pan               FULL PAN value (nullable; sensitive — see class javadoc)
     * @param uan               EPF universal account number (nullable)
     * @param esiNumber         ESIC insured-person number (nullable)
     * @param bankAccountNumber FULL bank account number (nullable; sensitive — never serialised)
     * @param ifscCode          bank IFSC code (nullable)
     * @param bankName          bank name (nullable)
     * @param departmentId      department id (nullable; soft reference on the contractor)
     * @param designationId     designation id (nullable; soft reference on the contractor)
     * @param managerId         reporting-manager employee id (nullable)
     * @param employmentType    employee-record employment type (nullable; carried for
     *                          completeness — the contractor master has no such column
     *                          and does not persist it)
     * @param joiningDate       ISO joining date as stored on the employee record
     *                          (nullable; consumer parses defensively)
     */
    record ContractorSourceFacts(
            String fullName,
            String email,
            String phone,
            String pan,
            String uan,
            String esiNumber,
            String bankAccountNumber,
            String ifscCode,
            String bankName,
            String departmentId,
            String designationId,
            String managerId,
            String employmentType,
            String joiningDate) {
    }

    /**
     * Facts for one LIVE (non-soft-deleted) employee of one tenant.
     * Empty when the employee does not exist in that tenant — a
     * foreign-tenant id is indistinguishable from an unknown id.
     */
    Optional<ContractorSourceFacts> fetch(String tenantId, String employeeId);
}
