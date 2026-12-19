package com.workzenhr.modules.employees.application;

import java.math.BigDecimal;

/**
 * Mirror of TS {@code EmployeeDTO} (employees/types.ts) + the bank fields
 * carried by {@code toEmployeeDTO}. Sensitive fields (salaryMonthly,
 * bankAccountNumber, bankName/bankAccountLast4, pan/panLast4, emergency
 * contacts, uan/esiNumber/pfNumber, epsEligible/pfExempt) are null unless the
 * caller holds {@code employees:read_salary}; {@code ifscCode} is non-sensitive
 * and visible whenever present. {@code bankAccountNumber} is explicitly null
 * (not omitted) without the gate. {@code locationId} is non-sensitive;
 * {@code previousEmploymentId} (V15 rehire link) is null except on records
 * created by the rehire path.
 */
public record EmployeeDTO(
        String id,
        String employeeCode,
        String firstName,
        String lastName,
        String name,
        String email,
        String phone,
        String dateOfBirth,
        String gender,
        String departmentId,
        String departmentName,
        String designationId,
        String designationTitle,
        String managerId,
        String managerName,
        String employmentType,
        String employmentStatus,
        String joiningDate,
        String exitDate,
        Integer probationMonths,
        String confirmedAt,
        String workLocation,
        String address,
        String city,
        String state,
        String pincode,
        BigDecimal salaryMonthly,
        String bankName,
        String bankAccountNumber,
        String ifscCode,
        String bankAccountLast4,
        String panLast4,
        String pan,
        String emergencyContactName,
        String emergencyContactPhone,
        String uan,
        String esiNumber,
        String pfNumber,
        Boolean epsEligible,
        Boolean pfExempt,
        Boolean hasLogin,
        String createdAt,
        String locationId,
        String previousEmploymentId) {
}
