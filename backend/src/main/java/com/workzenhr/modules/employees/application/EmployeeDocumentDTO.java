package com.workzenhr.modules.employees.application;

/**
 * Employees-local summary of the documents-owned DocumentDTO as embedded by
 * getEmployeeDetail (after canSeeDocument visibility filtering).
 */
public record EmployeeDocumentDTO(
        String id,
        String name,
        String category,
        String employeeId,
        String employeeName,
        Long sizeBytes,
        String mimeType,
        String visibility,
        String expiresAt,
        String uploadedBy,
        String createdAt) {
}
