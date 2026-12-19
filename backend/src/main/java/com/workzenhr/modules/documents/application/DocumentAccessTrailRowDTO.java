package com.workzenhr.modules.documents.application;

/**
 * One row of the tenant-wide access trail (issue #116) for HR admins:
 * who downloaded what, when, from where. {@code documentName} is resolved
 * from the register when the document still exists.
 */
public record DocumentAccessTrailRowDTO(
        String id,
        String documentId,
        String documentName,
        String documentVersionId,
        String userId,
        String actorEmail,
        String action,
        String ip,
        String createdAt) {
}
