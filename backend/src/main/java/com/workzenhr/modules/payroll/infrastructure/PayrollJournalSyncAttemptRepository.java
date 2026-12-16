package com.workzenhr.modules.payroll.infrastructure;

import com.workzenhr.modules.payroll.domain.PayrollJournalSyncAttempt;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Books sync attempt log (V34, slice W1). All reads are tenant-scoped.
 * The {@code (tenant_id, journal_id, payload_hash)} unique in V34 is the
 * idempotency backstop behind
 * {@link #findByTenantIdAndJournalIdAndPayloadHash}: an identical
 * re-prepared payload resolves to the existing row instead of inserting
 * a duplicate. Regeneration deletes through find +
 * {@code deleteAllInBatch} (the journal-line precedent) before the
 * journal header is deleted.
 */
public interface PayrollJournalSyncAttemptRepository
        extends JpaRepository<PayrollJournalSyncAttempt, String> {

    /** The existing attempt for one exact payload of one journal, when already prepared. */
    Optional<PayrollJournalSyncAttempt> findByTenantIdAndJournalIdAndPayloadHash(
            String tenantId, String journalId, String payloadHash);

    /** Every attempt of one journal (regeneration cleanup). */
    List<PayrollJournalSyncAttempt> findByTenantIdAndJournalId(String tenantId, String journalId);
}
