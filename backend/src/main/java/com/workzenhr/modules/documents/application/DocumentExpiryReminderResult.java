package com.workzenhr.modules.documents.application;

import java.util.List;

/**
 * Outcome of a bulk expiry reminder (issue #116). {@code notified} counts
 * delivered in-app notifications, {@code skipped} counts documents without a
 * linked employee login (or where delivery failed), and
 * {@code skippedDocumentIds} names them so HR can act manually.
 */
public record DocumentExpiryReminderResult(int notified, int skipped, List<String> skippedDocumentIds) {

    public DocumentExpiryReminderResult {
        skippedDocumentIds = skippedDocumentIds == null ? List.of() : List.copyOf(skippedDocumentIds);
    }
}
