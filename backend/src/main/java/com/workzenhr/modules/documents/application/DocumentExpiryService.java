package com.workzenhr.modules.documents.application;

import java.util.List;

/**
 * Expiry worklist and reminders (issue #116). The register already stores
 * {@code expiresAt}; this service groups the visible rows into 7/30/60-day
 * buckets for the admin view and sends in-app reminders to the linked
 * employee. A scheduled nightly job and e-mail delivery are future work
 * (notifications module), so reminders are an explicit HR action today.
 */
public interface DocumentExpiryService {

    /** GET /documents/expiring?days=60 — bucketed visible rows (default 60 days). */
    DocumentExpirySummaryDTO summary(DocumentActorContext ctx, Integer days);

    /**
     * POST /documents/expiry-reminders (perm documents:write) — notifies the
     * linked employee of each chosen (or all soon-expiring) document.
     */
    DocumentExpiryReminderResult sendReminders(
            DocumentActorContext ctx, DocumentExpiryReminderRequest request);
}
