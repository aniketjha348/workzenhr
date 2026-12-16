package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.employees.domain.Employee;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Pure patch inputs for {@link EmployeeServiceImpl#patchEmployee}: the
 * field validations that need no database and the non-null field
 * application onto the entity. Salary/status/self guards, the
 * rank/OWNER login side effects, every existence/duplicate/cycle check,
 * the save and all event/history writes stay in the facade, in their
 * original order. Not a Spring bean: no proxy, no transaction boundary
 * of its own.
 */
final class EmployeePatchSupport {

    private EmployeePatchSupport() {
    }

    /** Pure patch validations, in the original order and with the original messages. */
    static void validateBasics(EmployeePatchRequest request) {
        if (request.firstName() != null) {
            requireNonBlank(request.firstName(), "First name must not be blank.");
        }
        if (request.lastName() != null) {
            requireNonBlank(request.lastName(), "Last name must not be blank.");
        }
        EmployeeMappingSupport.requireRealDateIfPresent(request.dateOfBirth(), "Date of birth");
        EmployeeMappingSupport.requireRealDateIfPresent(request.joiningDate(), "Joining date");
        if (request.gender() != null && !EmployeeMappingSupport.GENDERS.contains(request.gender())) {
            throw new BusinessException("Invalid gender.");
        }
        if (request.employmentType() != null) {
            EmployeeCreateSupport.requireEmploymentType(request.employmentType());
        }
        if (request.employmentStatus() != null) {
            EmployeeCreateSupport.requireStatus(request.employmentStatus());
        }
        if (request.salaryMonthly() != null && request.salaryMonthly().signum() < 0) {
            throw new BusinessException("Salary must not be negative.");
        }
    }

    /**
     * Null means no change (see the facade Javadoc); non-null values are
     * applied in the original field order, then {@code updatedAt} is stamped.
     * {@code email} is the already-normalized address from the facade.
     */
    static void apply(Employee employee, EmployeePatchRequest request, String email) {
        if (request.firstName() != null) employee.setFirstName(request.firstName().trim());
        if (request.lastName() != null) employee.setLastName(request.lastName().trim());
        if (request.email() != null) employee.setEmail(email);
        if (request.phone() != null) employee.setPhone(request.phone());
        if (request.dateOfBirth() != null) employee.setDateOfBirth(request.dateOfBirth());
        if (request.gender() != null) employee.setGender(request.gender());
        if (request.address() != null) employee.setAddress(request.address());
        if (request.city() != null) employee.setCity(request.city());
        if (request.state() != null) employee.setState(request.state());
        if (request.pincode() != null) employee.setPincode(request.pincode());
        if (request.departmentId() != null) employee.setDepartmentId(EmployeeMappingSupport.blankToNull(request.departmentId()));
        if (request.designationId() != null) employee.setDesignationId(EmployeeMappingSupport.blankToNull(request.designationId()));
        if (request.managerId() != null) employee.setManagerId(EmployeeMappingSupport.blankToNull(request.managerId()));
        if (request.locationId() != null) employee.setLocationId(EmployeeMappingSupport.blankToNull(request.locationId()));
        if (request.employmentType() != null) employee.setEmploymentType(request.employmentType());
        if (request.employmentStatus() != null) employee.setEmploymentStatus(request.employmentStatus());
        if (request.joiningDate() != null) employee.setJoiningDate(request.joiningDate());
        if (request.workLocation() != null) employee.setWorkLocation(request.workLocation());
        if (request.salaryMonthly() != null) employee.setSalaryMonthly(request.salaryMonthly());
        if (request.bonusNote() != null) employee.setBonusNote(request.bonusNote());
        if (request.emergencyContactName() != null) employee.setEmergencyContactName(request.emergencyContactName());
        if (request.emergencyContactPhone() != null) employee.setEmergencyContactPhone(request.emergencyContactPhone());
        if (request.bankName() != null) employee.setBankName(request.bankName());
        if (request.bankAccountLast4() != null) employee.setBankAccountLast4(request.bankAccountLast4());
        if (request.bankAccountNumber() != null) {
            employee.setBankAccountNumber(request.bankAccountNumber());
            employee.setBankAccountLast4(EmployeeMappingSupport.last4(request.bankAccountNumber()));
        }
        if (request.ifscCode() != null) employee.setIfscCode(EmployeeCreateSupport.upperOrNull(request.ifscCode()));
        if (request.panLast4() != null) employee.setPanLast4(request.panLast4());
        if (request.pan() != null) {
            String pan = EmployeeCreateSupport.upperOrNull(request.pan());
            employee.setPan(pan);
            employee.setPanLast4(EmployeeMappingSupport.last4(pan));
        }
        if (request.uan() != null) employee.setUan(request.uan());
        if (request.esiNumber() != null) employee.setEsiNumber(request.esiNumber());
        if (request.pfNumber() != null) employee.setPfNumber(request.pfNumber());
        if (request.epsEligible() != null) employee.setEpsEligible(request.epsEligible());
        if (request.pfExempt() != null) employee.setPfExempt(request.pfExempt());
        employee.setUpdatedAt(Instant.now());
    }

    static boolean sameAmount(BigDecimal a, BigDecimal b) {
        if (a == null || b == null) {
            return a == b;
        }
        return a.compareTo(b) == 0;
    }

    static String amountText(BigDecimal amount) {
        return amount == null ? "0" : amount.toPlainString();
    }

    private static void requireNonBlank(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(message);
        }
    }
}
