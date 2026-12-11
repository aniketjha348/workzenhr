package com.workzenhr.platform.tenant;

import java.util.Map;

/**
 * Statutory payroll facts that live on the employee record (employees-owned)
 * but are needed by payroll, which must not import the employees module
 * (ArchUnit boundary). Adapter lives in employees infrastructure; every
 * lookup is tenant-scoped and ignores soft-deleted rows.
 *
 * @see #profilesById(String, Iterable)
 */
public interface EmployeePayrollProfilePort {

    /**
     * @param pfExempt    employee opted out of EPF contributions (never PF)
     * @param epsEligible employee contributes to EPS (pension) instead of/alongside PF
     * @param uan         EPF universal account number (nullable; statutory-export identity)
     * @param pfNumber    PF account number (nullable; ECR identifier fallback when UAN is blank)
     * @param esiNumber   ESIC insured-person number (nullable)
     * @param employeeCode tenant employee code (nullable)
     * @param fullName    display name joined from first/last name (nullable)
     * @param state       employee-record state (nullable; PT statement jurisdiction, preferred source)
     * @param workLocation free-text work location (nullable; PT statement fallback when state is blank)
     * @param bankAccountPresent whether a bank account number is on record (Wave BK; null = unknown, validation skips)
     * @param ifscPresent whether an IFSC code is on record (null = unknown)
     * @param panPresent  whether a PAN is on record (null = unknown)
     * @param employmentType free-text employment type (e.g. {@code FULL_TIME}/{@code CONTRACT}; nullable;
     *                       null = unknown, EMPLOYEE_TYPE pay-group resolution then treats the employee
     *                       as a non-member)
     * @param joiningDate   ISO {@code yyyy-MM-dd} joining date (Task 10, H2; nullable;
     *                       null/unparseable = unknown, first-payslip TDS then falls back
     *                       to the remaining-months-in-FY period index)
     */
    record EmployeePayrollProfile(String employeeId, Boolean pfExempt, Boolean epsEligible,
                                  String uan, String pfNumber, String esiNumber, String employeeCode,
                                  String fullName, String state, String workLocation,
                                  Boolean bankAccountPresent, Boolean ifscPresent, Boolean panPresent,
                                  String employmentType, String joiningDate) {

        /** Backward-compatible constructor carrying only the statutory flags (identity fields absent); employmentType/joiningDate unknown (null). */
        public EmployeePayrollProfile(String employeeId, Boolean pfExempt, Boolean epsEligible) {
            this(employeeId, pfExempt, epsEligible, null, null, null, null, null, null, null, null, null, null, null, null);
        }

        /** Pre-presence-fields construction (Wave W1 arity): presence facts unknown (null = validation skips); employmentType/joiningDate unknown (null). */
        public EmployeePayrollProfile(String employeeId, Boolean pfExempt, Boolean epsEligible,
                                      String uan, String pfNumber, String esiNumber, String employeeCode,
                                      String fullName, String state, String workLocation) {
            this(employeeId, pfExempt, epsEligible, uan, pfNumber, esiNumber, employeeCode,
                    fullName, state, workLocation, null, null, null, null, null);
        }

        /** Pre-employmentType canonical construction (Wave BL arity): employmentType/joiningDate unknown (null). */
        public EmployeePayrollProfile(String employeeId, Boolean pfExempt, Boolean epsEligible,
                                      String uan, String pfNumber, String esiNumber, String employeeCode,
                                      String fullName, String state, String workLocation,
                                      Boolean bankAccountPresent, Boolean ifscPresent, Boolean panPresent) {
            this(employeeId, pfExempt, epsEligible, uan, pfNumber, esiNumber, employeeCode,
                    fullName, state, workLocation, bankAccountPresent, ifscPresent, panPresent, null, null);
        }

        /** Pre-joiningDate canonical construction (Wave S4 arity): joiningDate unknown (null). */
        public EmployeePayrollProfile(String employeeId, Boolean pfExempt, Boolean epsEligible,
                                      String uan, String pfNumber, String esiNumber, String employeeCode,
                                      String fullName, String state, String workLocation,
                                      Boolean bankAccountPresent, Boolean ifscPresent, Boolean panPresent,
                                      String employmentType) {
            this(employeeId, pfExempt, epsEligible, uan, pfNumber, esiNumber, employeeCode,
                    fullName, state, workLocation, bankAccountPresent, ifscPresent, panPresent,
                    employmentType, null);
        }
    }

    /** Payroll facts for the given employees (missing ids are simply absent from the map). */
    Map<String, EmployeePayrollProfile> profilesById(String tenantId, Iterable<String> employeeIds);
}
