-- =============================================================================
-- WorkZenHR -- V31: Payroll GL accrual reversal (slice U2)
-- =============================================================================
-- ALTER-only (no new tables); V1__baseline.sql stays frozen, V21/V29
-- conventions reused. One change set:
--
--   payroll_journal gains reverses_journal_id (nullable varchar):
--     - NULL = an ORIGINAL journal (the only kind getJournalForRun returns)
--     - set  = the accrual REVERSAL of the original journal with that id
--
--   Composite FK (tenant_id, reverses_journal_id) -> payroll_journal
--   (tenant_id, id) keeps a reversal inside its own tenant; Postgres skips
--   the FK for originals (NULL part). A self-reversal CHECK backstops the
--   service, which never assigns a header its own id.
--
--   Uniqueness moves from the V21 one-journal-per-run unique
--   (uq_payroll_journal_tenant_run, dropped below) to two partial uniques:
--     - uq_payroll_journal_tenant_run_original:
--         (tenant_id, payroll_run_id) WHERE reverses_journal_id IS NULL
--         (still exactly one original per run)
--     - uq_payroll_journal_tenant_reversal:
--         (tenant_id, reverses_journal_id) WHERE reverses_journal_id IS NOT NULL
--         (at most one reversal per original; the service answers a second
--         reverse-accrual attempt with 409 before this index ever fires)
--   The partial unique on reverses_journal_id also serves the
--   already-reversed lookup, so no extra index is added for it. Existing
--   rows all read NULL (originals), so both partial uniques hold on
--   pre-V31 data by construction.
--
--   Regeneration contract (service): deleting a run's journal deletes its
--   reversal FIRST (the composite FK points reversal -> original), then
--   the original, then writes the fresh original — all in one transaction.
--
-- Prerequisites: Flyway runs versions in order (V21's payroll_journal and
-- V29's timing exist). Hibernate `validate` deploy contract: applied
-- together with the PayrollJournal entity (varchar(255) column added).
-- =============================================================================

ALTER TABLE payroll_journal
    ADD COLUMN IF NOT EXISTS reverses_journal_id varchar(255);

ALTER TABLE payroll_journal
    ADD CONSTRAINT fk_payroll_journal_reverses_tenant
        FOREIGN KEY (tenant_id, reverses_journal_id) REFERENCES payroll_journal (tenant_id, id);

ALTER TABLE payroll_journal
    ADD CONSTRAINT chk_payroll_journal_reversal_not_self
        CHECK (reverses_journal_id IS NULL OR reverses_journal_id <> id);

DROP INDEX IF EXISTS uq_payroll_journal_tenant_run;

CREATE UNIQUE INDEX uq_payroll_journal_tenant_run_original
    ON payroll_journal (tenant_id, payroll_run_id)
    WHERE reverses_journal_id IS NULL;

CREATE UNIQUE INDEX uq_payroll_journal_tenant_reversal
    ON payroll_journal (tenant_id, reverses_journal_id)
    WHERE reverses_journal_id IS NOT NULL;
