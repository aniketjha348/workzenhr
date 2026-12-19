package com.workzenhr.modules.documents.application;

/**
 * One row of a document's version chain (issue #116). {@code current} marks
 * the version the register points at; older rows stay downloadable.
 * Timestamps are ISO-8601 strings, matching the other documents DTOs.
 */
public record DocumentVersionDTO(
        String id,
        String documentId,
        Integer versionNumber,
        String name,
        Long sizeBytes,
        String mimeType,
        String uploadedBy,
        String note,
        String createdAt,
        boolean current) {
}
