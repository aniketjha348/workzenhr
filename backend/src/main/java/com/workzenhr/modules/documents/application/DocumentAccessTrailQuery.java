package com.workzenhr.modules.documents.application;

/**
 * Filters for the tenant-wide access trail (issue #116). All optional:
 * {@code documentId} narrows to one document, {@code action} is the exact
 * log action (DOWNLOAD / DOWNLOAD_VERSION), {@code actor} is a case-insensitive
 * substring of the actor email. Page defaults 1, pageSize defaults 25 (max 100).
 */
public record DocumentAccessTrailQuery(
        String documentId, String action, String actor, Integer page, Integer pageSize) {
}
