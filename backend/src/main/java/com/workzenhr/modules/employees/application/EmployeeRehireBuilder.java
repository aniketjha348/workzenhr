package com.workzenhr.modules.employees.application;

import com.workzenhr.modules.employees.domain.Employee;

/**
 * Pure rehire mapping for {@link EmployeeServiceImpl#rehireEmployee}:
 * builds the {@link EmployeeCreateRequest} to feed into the shared create
 * path from the EXITED source record plus the rehire overrides. Permission
 * checks (salary-copy gating input), the source-EXITED guard, seat
 * enforcement and the create call itself stay in the facade. Not a Spring
 * bean: no proxy, no transaction boundary of its own.
 */
final class EmployeeRehireBuilder {

    private EmployeeRehireBuilder() {
    }

    /**
     * Identity/statutory fields copy from the source; joiningDate is required
     * and department/designation/manager/location/type/email/probation/login
     * override the copy when present. Salary and bank account number copy
     * only when {@code withSalary} (computed by the facade from
     * {@code employees:read_salary}); probationMonths comes from the request
     * only, and employmentStatus is left null for the create path to derive.
     */
    static EmployeeCreateRequest buildCreateRequest(Employee source, RehireRequest request, boolean withSalary) {
        return new EmployeeCreateRequest(
                source.getFirstName(),
                source.getLastName(),
                request.email() != null ? request.email() : source.getEmail(),
                source.getPhone(),
                source.getDateOfBirth(),
                source.getGender(),
                source.getAddress(),
                source.getCity(),
                source.getState(),
                source.getPincode(),
                request.departmentId() != null ? request.departmentId() : source.getDepartmentId(),
                request.designationId() != null ? request.designationId() : source.getDesignationId(),
                request.managerId() != null ? request.managerId() : source.getManagerId(),
                request.employmentType() != null ? request.employmentType() : source.getEmploymentType(),
                null,
                request.probationMonths(),
                request.joiningDate(),
                source.getWorkLocation(),
                withSalary ? source.getSalaryMonthly() : null,
                source.getBonusNote(),
                source.getEmergencyContactName(),
                source.getEmergencyContactPhone(),
                source.getBankName(),
                withSalary ? source.getBankAccountNumber() : null,
                source.getIfscCode(),
                source.getBankAccountLast4(),
                source.getPanLast4(),
                source.getPan(),
                source.getUan(),
                source.getEsiNumber(),
                source.getPfNumber(),
                source.getEpsEligible(),
                source.getPfExempt(),
                request.createLogin(),
                request.loginPassword(),
                request.loginRole(),
                request.locationId() != null ? request.locationId() : source.getLocationId());
    }

    /** HIRED-event suffix annotating a rehire create (source code, or a generic label when unset). */
    static String hireEventSuffix(Employee source) {
        String sourceCode = source.getEmployeeCode() == null ? "previous employment" : source.getEmployeeCode();
        return " (rehire of " + sourceCode + ")";
    }
}
