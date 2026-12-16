package com.workzenhr.modules.employees.application;

/**
 * One effective-dated history row (V15): a single field change captured by
 * patchEmployee. {@code oldValue}/{@code newValue} are the raw field values
 * (ids / status strings, null when unset); {@code effectiveFrom} is
 * YYYY-MM-DD.
 */
public record EmployeeHistoryDTO(
        String id,
        String employeeId,
        String fieldName,
        String oldValue,
        String newValue,
        String effectiveFrom,
        String changedBy,
        String createdAt) {
}
