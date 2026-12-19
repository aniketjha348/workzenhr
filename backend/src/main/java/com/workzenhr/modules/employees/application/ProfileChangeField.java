package com.workzenhr.modules.employees.application;

import com.workzenhr.modules.employees.domain.Employee;

/**
 * The fields an employee may propose changing through an ESS profile change
 * request (issue #108), with the same length/format rules as
 * {@link EmployeePatchRequest}. Deliberately limited to self-maintained
 * contact/identity data: work email (login identity), department,
 * designation, manager, status, salary and the statutory/bank fields
 * (PAN/UAN/bank account) stay HR-only because they are salary-gated or drive
 * payroll and access decisions.
 */
enum ProfileChangeField {

    PHONE("phone", 20),
    DATE_OF_BIRTH("dateOfBirth", 32),
    GENDER("gender", 32),
    ADDRESS("address", 200),
    CITY("city", 60),
    STATE("state", 60),
    PINCODE("pincode", 12),
    EMERGENCY_CONTACT_NAME("emergencyContactName", 80),
    EMERGENCY_CONTACT_PHONE("emergencyContactPhone", 20);

    private final String key;
    private final int maxLength;

    ProfileChangeField(String key, int maxLength) {
        this.key = key;
        this.maxLength = maxLength;
    }

    String key() {
        return key;
    }

    int maxLength() {
        return maxLength;
    }

    static ProfileChangeField fromKey(String key) {
        if (key != null) {
            for (ProfileChangeField field : values()) {
                if (field.key.equals(key)) {
                    return field;
                }
            }
        }
        return null;
    }

    /** Validates one proposed value and returns it normalized (trimmed, upper-cased where relevant). */
    String validate(String value) {
        String normalized = value == null ? null : value.trim();
        if (normalized != null && normalized.length() > maxLength) {
            throw new com.workzenhr.common.BusinessException(
                    "The proposed value for " + key + " is too long (max " + maxLength + " characters).");
        }
        switch (this) {
            case DATE_OF_BIRTH -> {
                if (normalized != null && !normalized.isEmpty()) {
                    EmployeeMappingSupport.requireRealDateIfPresent(normalized, "Date of birth");
                }
            }
            case GENDER -> {
                if (normalized != null && !normalized.isEmpty()) {
                    String upper = normalized.toUpperCase(java.util.Locale.ROOT);
                    if (!EmployeeMappingSupport.GENDERS.contains(upper)) {
                        throw new com.workzenhr.common.BusinessException("Invalid gender.");
                    }
                    return upper;
                }
            }
            default -> {
                // length rule only
            }
        }
        return normalized == null || normalized.isEmpty() ? null : normalized;
    }

    void apply(Employee employee, String value) {
        switch (this) {
            case PHONE -> employee.setPhone(value);
            case DATE_OF_BIRTH -> employee.setDateOfBirth(value);
            case GENDER -> employee.setGender(value);
            case ADDRESS -> employee.setAddress(value);
            case CITY -> employee.setCity(value);
            case STATE -> employee.setState(value);
            case PINCODE -> employee.setPincode(value);
            case EMERGENCY_CONTACT_NAME -> employee.setEmergencyContactName(value);
            case EMERGENCY_CONTACT_PHONE -> employee.setEmergencyContactPhone(value);
        }
    }

    String currentValue(Employee employee) {
        return switch (this) {
            case PHONE -> employee.getPhone();
            case DATE_OF_BIRTH -> employee.getDateOfBirth();
            case GENDER -> employee.getGender();
            case ADDRESS -> employee.getAddress();
            case CITY -> employee.getCity();
            case STATE -> employee.getState();
            case PINCODE -> employee.getPincode();
            case EMERGENCY_CONTACT_NAME -> employee.getEmergencyContactName();
            case EMERGENCY_CONTACT_PHONE -> employee.getEmergencyContactPhone();
        };
    }
}
