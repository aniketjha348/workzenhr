-- =============================================================================
-- WorkZenHR -- V5: Fractional LOP days + per-employee divisor (Wave AD)
-- =============================================================================
-- Additive only. V1__baseline.sql (frozen), V2__tenant_rls.sql,
-- V3__composite_fk_normalisation.sql and V4__payroll_universal_engine.sql
-- are untouched. Both payroll tables are already RLS-enabled in V2, so new
-- columns inherit the owning table's existing policy; no new FKs.
--
-- What this migration adds:
--   payroll_payslips.paid_days / .lop_days integer -> numeric(14,2)
--       Wave AD fractional days: HALF_DAY attendance and fractional manual
--       LOP inputs (e.g. 2.5) prorate the payslip; integer arithmetic can
--       no longer represent them. Existing values convert losslessly
--       (USING cast), matching the BigDecimal(14,2) entity mapping.
--   payroll_salary_structures.divisor_working_days integer (nullable)
--       Per-employee divisor override: when set (1..31, validated at
--       structure create), this employee's proration uses this divisor
--       instead of the run divisor from the rule-pack processing mode.
--       NULL = run divisor (the Wave AC behaviour for all existing rows).
--
-- Prerequisites: run as table owner (or superuser). Deploy contract:
-- Hibernate `validate` requires this migration applied together with the
-- Wave AD entities.
-- =============================================================================

ALTER TABLE payroll_payslips ALTER COLUMN paid_days TYPE numeric(14,2) USING paid_days::numeric(14,2);
ALTER TABLE payroll_payslips ALTER COLUMN lop_days TYPE numeric(14,2) USING lop_days::numeric(14,2);

ALTER TABLE payroll_salary_structures ADD COLUMN divisor_working_days integer;
