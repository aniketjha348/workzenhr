-- =============================================================================
-- WorkZenHR -- V18: Backfill payroll_payslips.eps_wages (Wave BK open item)
-- =============================================================================
-- Data-only migration: one UPDATE, no schema change (Hibernate `validate`
-- unaffected). V1__baseline.sql stays frozen; this file owns V18.
--
-- WHY: the payroll assembler (`PayrollRunComputeAssembler#toPayslip`) never
-- persisted `epsWages` until Wave BK fixed it, so every historical payslip
-- carries eps_wages = NULL even though pf_wages was stored. The ECR export
-- derives the EPS diversion as round(epsWages x 8.33%) and reads 0/null for
-- those rows unless eps_wages is reconstructed.
--
-- DERIVATION (mirrors the compute engine exactly):
--   PayrollEngineCore computes
--       epsWages = pfWages.min(wageCeilingMonthly)
--   i.e. EPS wages are the PF wage capped at the monthly wage ceiling. The
--   ceiling is period-aware (StatutoryPresetsFy, PF slice):
--     * pay periods starting before 2026-10-01 ......... Rs 15,000
--       (the Rs 25,000 revision took effect 2026-09-17; the September 2026
--        period started before the notification, so it stays at 15,000 --
--        PF_CEILING_25000_FIRST_PAY_PERIOD_START = 2026-10-01)
--     * pay periods starting 2026-10-01 onwards ........ Rs 25,000
--   The stored payslip does not carry its period, so the ceiling is resolved
--   from the parent run row (payroll_runs.period_year/period_month): period
--   key year*100+month >= 202610 selects 25000, everything earlier 15000.
--
-- COLUMN VERIFICATION (V1__baseline.sql, payroll_payslips @697 / payroll_runs
-- @750; Payslip/PayrollRun entities agree):
--   payroll_payslips: id, tenant_id, payroll_run_id, employee_id,
--                     pf_wages numeric(14,2), eps_wages numeric(14,2)
--   payroll_runs:     id, tenant_id, period_month int, period_year int
--   Join: r.id = p.payroll_run_id AND r.tenant_id = p.tenant_id (composite
--   tenant guard, same shape as PayslipRepository.existsForApprovedRunMonth).
--
-- GUARDS:
--   * Only rows with eps_wages IS NULL are touched -- rows written after the
--     assembler fix already carry the engine value and are never overwritten.
--     Re-running this migration is therefore a no-op.
--   * Only rows with pf_wages IS NOT NULL are backfilled. pf_wages = 0 (PF
--     exempt / not enabled) backfills eps_wages = 0, matching the engine
--     (epsWages stays 0 whenever the PF base is not positive).
--   * An orphan payslip (no matching run row) resolves the scalar subquery
--     to NULL -> CASE falls to the ELSE branch (15000). No such orphans are
--     expected (composite FKs), this is only a defensive default.
--
-- HONEST LIMIT: the backfill assumes the vendor-preset ceiling. A tenant who
-- published a custom pf.wageCeilingMonthly in a rule pack for a historical
-- period computed eps_wages under that custom ceiling, which cannot be
-- reconstructed from pf_wages alone; such rows get the preset ceiling. (The
-- live engine still honours tenant packs going forward -- only this
-- historical reconstruction is preset-based.)
--
-- RLS: payroll_payslips is ENABLE+FORCE RLS (V2). Run this migration as a
-- role that bypasses RLS (superuser / BYPASSRLS, i.e. the Flyway migration
-- user), otherwise the tenant policy hides every row and the UPDATE affects
-- zero rows. Prerequisites: V1..V17 applied.
-- =============================================================================

UPDATE payroll_payslips p
SET eps_wages = LEAST(pf_wages, CASE
        WHEN (SELECT r.period_year * 100 + r.period_month
                FROM payroll_runs r
               WHERE r.tenant_id = p.tenant_id
                 AND r.id = p.payroll_run_id) >= 202610
        THEN 25000
        ELSE 15000
    END)
WHERE p.eps_wages IS NULL
  AND p.pf_wages IS NOT NULL;
