-- =============================================================================
-- WorkZenHR — V42: leave write-path concurrency guards
-- =============================================================================
-- Closes two lost-update / double-post races in the leave module (audit
-- findings H2/H3, 2026-12-12). Forward-only: V1__baseline.sql stays frozen.
--
-- 1. Accrual period stamp. LeaveAccrualServiceImpl dedupes a monthly accrual
--    by looking for a ledger row with note 'ACCRUAL:YYYY-MM'. Before this
--    migration that check had no unique backstop (only a non-unique index),
--    so two overlapping accrual passes on different instances both passed
--    the check and double-credited. The partial unique index below makes the
--    second INSERT fail at the database (SQLSTATE 23505), regardless of
--    application-level locking. The application now also serializes on the
--    balance row (SELECT ... FOR UPDATE) so the loser does not surface a
--    409; the index is the last line of defence, not the primary mechanism.
--
-- 2. The index is partial on `type = 'ACCRUAL'` so the approve/reject/
--    cancel ledger rows (which may legitimately carry the same note shape
--    in future — e.g. an adjustment per period) are unaffected.
--
-- Preflight: if an environment already double-posted before this fix, the
-- unique index below fails. Inspect (and resolve deliberately — decide
-- whether the extra credit should be reversed with a compensating entry)
-- any duplicates with:
--   SELECT tenant_id, employee_id, leave_type_id, note, count(*)
--     FROM leave_ledger_entry WHERE type = 'ACCRUAL'
--    GROUP BY 1,2,3,4 HAVING count(*) > 1;
--
-- Verified against PostgreSQL 16: Flyway applied V42, both indexes exist,
-- and a duplicate ACCRUAL insert raises 23505 on uq_leave_ledger_period_stamp.
-- Any write to leave_ledger_entry now also needs INSERT on the table under
-- the row-security policy — no new grant is required (the existing app-role
-- grant covers it).
-- This migration must run as the table owner / migrator (the role that runs
-- Flyway), not as workzenhr_app.

-- fast path for the dedupe lookup (tenant, employee, type, note)
create index if not exists idx_leave_ledger_period_stamp
    on leave_ledger_entry (tenant_id, employee_id, leave_type_id, note);

-- hard backstop: at most one accrual stamp per (tenant, employee, type, note)
create unique index if not exists uq_leave_ledger_period_stamp
    on leave_ledger_entry (tenant_id, employee_id, leave_type_id, note)
    where type = 'ACCRUAL';

comment on index uq_leave_ledger_period_stamp is
    'V42: one ACCRUAL ledger row per (tenant, employee, type, period note); prevents double-posting accrual.';
