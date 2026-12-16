package com.workzenhr.modules.payroll.application;

/**
 * Result of {@link PayrollJournalService#buildSyncPayload}: the Books-import
 * JSON for one journal plus its SHA-256 hash. {@code alreadySynced} is true
 * when an identical payload was prepared before (same journal + hash row in
 * {@code payroll_journal_sync_attempt}) - re-handing the same file to the
 * accountant is then a no-op decision, not an error. No external API is
 * called: the payload is handed to the Zoho Books import / accountant.
 */
public record PayrollJournalSyncPayloadResponse(
        String journalId,
        String payloadJson,
        String payloadHash,
        boolean alreadySynced) {
}
