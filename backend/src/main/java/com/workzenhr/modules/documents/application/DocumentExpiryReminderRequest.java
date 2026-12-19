package com.workzenhr.modules.documents.application;

import java.util.List;

/**
 * Bulk expiry reminder request (issue #116). {@code documentIds} null/empty
 * means "every visible document expiring within {@code days}" (default 30,
 * clamped to 1..365). Re-sending is not de-duplicated in this slice.
 */
public record DocumentExpiryReminderRequest(List<String> documentIds, Integer days) {
}
