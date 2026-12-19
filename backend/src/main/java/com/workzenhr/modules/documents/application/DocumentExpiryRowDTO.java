package com.workzenhr.modules.documents.application;

/**
 * One expiring document with its distance to expiry (issue #116).
 * {@code bucket}: EXPIRED | DUE_7 | DUE_30 | DUE_60. {@code daysUntilExpiry}
 * is negative once the date has passed.
 */
public record DocumentExpiryRowDTO(DocumentDTO document, long daysUntilExpiry, String bucket) {
}
