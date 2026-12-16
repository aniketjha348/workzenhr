package com.workzenhr.modules.documents.application;

/**
 * Port of {@code DocumentDTO} in {@code modules/documents/types.ts}.
 * {@code createdAt} is an ISO-8601 string and {@code expiresAt} a
 * {@code YYYY-MM-DD} string (or null), exactly as the TS DTO emits.
 * {@code employeeName} is resolved from the employees module by the service.
 */
public record DocumentDTO(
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
