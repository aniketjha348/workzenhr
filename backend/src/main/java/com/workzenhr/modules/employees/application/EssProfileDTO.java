package com.workzenhr.modules.employees.application;

/**
 * ESS profile summary (designation/department are display names, or null).
 * The self-maintained contact fields (issue #108) are included so the ESS
 * profile-change form can prefill current values; salary/statutory/bank
 * fields are deliberately absent.
 */
public record EssProfileDTO(
        String employeeId,
        String name,
        String employeeCode,
        String designation,
        String department,
        String joiningDate,
        String phone,
        String dateOfBirth,
        String gender,
        String address,
        String city,
        String state,
        String pincode,
        String emergencyContactName,
        String emergencyContactPhone) {
}
