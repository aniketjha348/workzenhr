-- =============================================================================
-- WorkZenHR -- V25: contractor off-cycle payouts + portal token (Wave S2)
-- =============================================================================
-- ALTER-only changes to the two V22 tables; NO new table, so no new RLS
-- policy/grant is needed: payroll_contractor and
-- payroll_contractor_payslip keep the V22 ENABLE+FORCE row-level security,
-- deny-by-default policies and app/platform CRUD grants, and the new column
-- below inherits them.
--
-- ----------------------------------------------------------------------------
-- 1. PAYSLIP UNIQUENESS: period-unique -> run-scoped (off-cycle payouts)
-- ----------------------------------------------------------------------------
-- V22 declared UNIQUE (tenant_id, contractor_id, period_year, period_month)
-- UNCONDITIONALLY, so a contractor could have only ONE generated payslip per
-- month across ANY run: an OFF_CYCLE/BONUS/FINAL_SETTLEMENT payout in a month
-- that already had a REGULAR payslip could not be stored. The run service
-- (V19) already allows several run types per period; the contractor payslip
-- key must stop being the bottleneck.
--
--   BEFORE (V22): uq_payroll_contractor_payslip_tenant_contractor_period
--       UNIQUE (tenant_id, contractor_id, period_year, period_month)
--       -- one payslip per contractor per period, whichever run produced it
--
--   AFTER (V25): two partial unique indexes split by payroll_run_id nullness
--     a) run-attached payslips (the only kind generation creates today):
--        UNIQUE (tenant_id, contractor_id, payroll_run_id)
--        WHERE payroll_run_id IS NOT NULL
--        -- exactly one payslip per contractor PER RUN; a second run for the
--        -- same period (off-cycle/bonus/final-settlement) generates its own
--        -- row, while re-generating the SAME run still cannot double-pay.
--     b) run-less payslips (payroll_run_id IS NULL, allowed by V22):
--        UNIQUE (tenant_id, contractor_id, period_year, period_month)
--        WHERE payroll_run_id IS NULL
--        -- preserves the V22 exactly-once-per-period guard for the run-less
--        -- shape; a plain UNIQUE mentioning payroll_run_id cannot do this
--        -- because PostgreSQL treats NULLs as distinct, which would silently
--        -- allow unlimited run-less duplicates per period.
--
-- The spec's "(tenant, contractor, period, run)" key and the (a)+(b) pair are
-- equivalent here: every run-attached payslip's period is its run's period
-- (generation stamps both from the same run), so (tenant, contractor, run)
-- already implies (tenant, contractor, period, run) uniqueness. The narrower
-- (a) key additionally tolerates a hypothetical future run spanning periods.
--
-- Existing-data safety (the migration cannot fail on V22 data):
--   * Old rows are unique per (tenant, contractor, period), and a run has one
--     period, so no two old rows share (tenant, contractor, payroll_run_id)
--     with a non-null run -> index (a) build succeeds.
--   * Old run-less rows were unique per (tenant, contractor, period) -> the
--     partial index (b) is exactly the old constraint restricted to NULL runs.
--
-- Generation idempotency moves with the key: ContractorServiceImpl now skips
-- a contractor only when a payslip already exists for (tenant, contractor,
-- RUN), never merely for the period. Summary totals stay this-call-only.
-- ----------------------------------------------------------------------------

ALTER TABLE payroll_contractor_payslip
    DROP CONSTRAINT uq_payroll_contractor_payslip_tenant_contractor_period;

CREATE UNIQUE INDEX uq_payroll_contractor_payslip_tenant_contractor_run
    ON payroll_contractor_payslip (tenant_id, contractor_id, payroll_run_id)
    WHERE payroll_run_id IS NOT NULL;
CREATE UNIQUE INDEX uq_payroll_contractor_payslip_tenant_contractor_period_runless
    ON payroll_contractor_payslip (tenant_id, contractor_id, period_year, period_month)
    WHERE payroll_run_id IS NULL;

-- ----------------------------------------------------------------------------
-- 2. CONTRACTOR PORTAL TOKEN (hash only at rest)
-- ----------------------------------------------------------------------------
-- The contractor portal has no login/session: HR mints (or rotates) a random
-- token via POST /contractors/{id}/portal-token; the RAW token is returned
-- exactly once in that response and only its SHA-256 hex digest (64 chars)
-- is stored here. Public payslip reads present the raw token in the
-- X-Contractor-Token header; the service hashes it and looks the contractor
-- up by this column (see ContractorServiceImpl#listOwnPayslipsByPortalToken).
-- Re-minting overwrites the digest, so the previous token stops working
-- immediately (rotation = burn). The partial unique index keeps the digest
-- a safe global lookup key while allowing any number of token-less rows.
ALTER TABLE payroll_contractor
    ADD COLUMN portal_token_hash varchar(64);

CREATE UNIQUE INDEX uq_payroll_contractor_portal_token_hash
    ON payroll_contractor (portal_token_hash)
    WHERE portal_token_hash IS NOT NULL;

-- ----------------------------------------------------------------------------
-- 3. RLS: unchanged (see header) -- no new table, no policy/grant changes.
-- ----------------------------------------------------------------------------
-- Deploy contract: Hibernate `validate` runs together with the updated
-- PayrollContractor (portal_token_hash column) and PayrollContractorPayslip
-- (no JPA unique constraint -- partial indexes are not expressible in JPA,
-- the V19 PayrollRun precedent) entities.
