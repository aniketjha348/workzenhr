-- =============================================================================
-- WorkZenHR -- V34: Payroll GL journal Books sync attempt log (W1, round 3)
-- =============================================================================
-- Additive only; V1__baseline.sql stays frozen, V21/V29/V31 GL conventions
-- reused (lowercase create table, ENABLE+FORCE RLS, grants, composite
-- (tenant_id, parent) FKs on the V21 (tenant_id, id) unique index). One
-- new table:
--
--   payroll_journal_sync_attempt: one row per DISTINCT Books-import payload
--   prepared from a posted payroll_journal (originals and, via the
--   controller's ?journalId= override, accrual reversals alike):
--     - sync_format: 'BOOKS_JSON' only in this slice (the WorkZenHR
--       Books-import JSON shape built by PayrollJournalBooksPayload --
--       documented there as a WorkZenHR import shape, NOT verified
--       against a live Zoho Books API; no external HTTP call is made by
--       the sync-payload endpoint: the payload is handed to the
--       accountant / Books import and a live API push is deferred
--       pending credentials).
--     - status: 'PREPARED' only in this slice. PREPARED means the
--       payload was built and logged, NOT that Books accepted it; a
--       future live-push slice widens this CHECK with its own migration.
--     - payload_hash: lowercase hex SHA-256 (64 chars) of the exact
--       payload JSON string.
--     - payload_summary_json: totals/journal metadata ONLY (journal/run
--       ids, run period, journal date, reference number, narration,
--       timing, reversal link, line count, total debit/credit). Full
--       lines are deliberately NOT copied here: they are reproducible
--       byte-for-byte from payroll_journal_line for the journal, and
--       the payload hash pins which reproduction was handed off.
--
--   Idempotency: UNIQUE (tenant_id, journal_id, payload_hash). Preparing
--   the identical payload for the same journal again finds the existing
--   row and reports alreadySynced instead of inserting a duplicate; a
--   regenerated journal (fresh journal id, and/or different lines,
--   date or narration) yields a different hash and therefore a new row.
--   Regeneration deletes a journal's sync attempts together with the
--   journal (service delete-then-rebuild, reversal/original order
--   unchanged), so the restrict FK below never blocks a repost.
--
-- Prerequisites: Flyway runs versions in order (V21 payroll_journal with
-- its (tenant_id, id) unique exists; V29/V31 add timing/reverses columns
-- the summary may echo). Hibernate `validate` deploy contract: applied
-- together with the PayrollJournalSyncAttempt entity (varchar(255) ids,
-- varchar(64) hash, TEXT summary, timestamp(6) created_at -- DDL below
-- mirrors it exactly).
-- =============================================================================

create table payroll_journal_sync_attempt (
    id                  varchar(255) NOT NULL,
    tenant_id           varchar(255) NOT NULL,
    journal_id          varchar(255) NOT NULL,
    sync_format         varchar(255) NOT NULL DEFAULT 'BOOKS_JSON'
        CHECK (sync_format IN ('BOOKS_JSON')),
    status              varchar(255) NOT NULL DEFAULT 'PREPARED'
        CHECK (status IN ('PREPARED')),
    payload_hash        varchar(64)  NOT NULL
        CHECK (char_length(payload_hash) = 64),
    payload_summary_json text        NOT NULL,
    created_by          varchar(255),
    created_at          timestamp(6) NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT fk_payroll_journal_sync_attempt_journal_tenant
        FOREIGN KEY (tenant_id, journal_id) REFERENCES payroll_journal (tenant_id, id)
);
CREATE UNIQUE INDEX uq_payroll_journal_sync_attempt_tenant_id
    ON payroll_journal_sync_attempt (tenant_id, id);
CREATE UNIQUE INDEX uq_payroll_journal_sync_attempt_tenant_journal_hash
    ON payroll_journal_sync_attempt (tenant_id, journal_id, payload_hash);

-- ----------------------------------------------------------------------------
-- RLS: ENABLE + FORCE + deny-by-default policy + grants (V21 pattern)
-- ----------------------------------------------------------------------------
ALTER TABLE payroll_journal_sync_attempt ENABLE ROW LEVEL SECURITY;
ALTER TABLE payroll_journal_sync_attempt FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_payroll_journal_sync_attempt ON payroll_journal_sync_attempt
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_journal_sync_attempt TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_journal_sync_attempt TO workzenhr_platform;
