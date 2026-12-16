-- =============================================================================
-- WorkZenHR -- V17: Payroll arrears lines (Wave BJ/W4 arrears service wiring)
-- =============================================================================
-- Additive only; V1__baseline.sql stays frozen, V2/V12/V13 RLS + composite-FK
-- conventions reused. One new tenant table (ENABLE + FORCE RLS deny-by-default
-- policy + CRUD grants) and two FK-target unique indexes on pre-existing
-- payroll tables that V2 did not index (payroll_payslips,
-- payroll_salary_structures -- (tenant_id, id) is needed as an FK target).
--
-- What this migration adds:
--   payroll_arrears_lines
--       One row per (employee, payout run, source period, component) arrears
--       delta folded into a payout month's payslip by the arrears service
--       wiring. `source_payslip_id` is the finalized past payslip the delta
--       was computed against (REVISION kind); it is NULL for NEW_JOINEE rows
--       (the missed month has no payslip by definition -- the joining
--       structure is recorded in `revised_structure_id` instead).
--       `payout_run_id` is the run the delta was PAID with (signed deltas are
--       added to that run's PayslipComputation: earning deltas to gross,
--       statutory deltas to their own fields, net delta to net -- never
--       through otherDeductions; see PayrollArrearsAssembler).
--
-- DESIGN (one table, chosen over a header+lines pair):
--   * Component rows: one per non-zero ComponentDelta of a period
--     (component_key + category, finalized/revised/delta amounts). EARNING
--     rows sum (up to engine per-line rounding) to the period deltaGross;
--     DEDUCTION rows carry component-deduction deltas.
--   * Exactly one '__STATUTORY__' row per period (category='STATUTORY'):
--     finalized_amount = finalized net, revised_amount = revised net,
--     delta_amount = period deltaNet, and `statutory_deltas_json` (TEXT)
--     carries every statutory/employer delta of the period (deltaGross,
--     deltaPfEmployee, deltaEsiEmployee, deltaTds, deltaProfessionalTax,
--     deltaLwf, deltaOtherDeductions, deltaTotalDeductions, deltaNet,
--     deltaNetBeforeTds, deltaEmployerPf, deltaEmployerEsi, deltaLwfEmployer,
--     deltaPfWages, deltaEpsWages, deltaEsiWages, deltaEdli,
--     deltaGratuityProvision, deltaStatutoryBonus,
--     deltaEmployerContributions, deltaEmployerCost).
--     The statutory row is NOT additive with the component rows (its
--     delta_amount already nets gross against statutory deductions);
--     drill-down reads components for the "what changed" view and the
--     statutory row/JSON for the "how tax/statutory moved" view.
--   * TDS treatment (product decision for this slice, documented in code):
--     PAST-PERIOD delta -- ArrearsResult.deltaNet (which includes the
--     past-period TDS recompute delta) is what lands in the payout payslip.
--     Payout-month taxation of the arrears gross stays a follow-up;
--     deltaNetBeforeTds is persisted in statutory_deltas_json for it.
--
-- UNIQUE-GUARD RATIONALE (double-pay prevention):
--   Primary guard: (tenant_id, source_payslip_id, payout_run_id,
--   component_key, category) WHERE source_payslip_id IS NOT NULL, plus the
--   new-joinee companion (tenant_id, employee_id, payout_run_id,
--   period_year, period_month, component_key, category)
--   WHERE source_payslip_id IS NULL (Postgres unique indexes treat NULLs as
--   distinct, so one unconditional index cannot guard both shapes).
--   payout_run_id is STABLE across recalculate (recalculate deletes and
--   recreates the run's payslips under new ids, but the run row/id persist;
--   source payslip ids are past runs and never recreated), so this guard
--   keys the claim on the two stable ids. The alternative
--   (tenant_id, source_payslip_id, revised_structure_fingerprint) was
--   considered and rejected: it would need an invented canonical hash
--   definition, and it would PERMIT a second full-delta payment when a
--   later revision changes the fingerprint (the calculator delta is always
--   revised-vs-finalized, never incremental-vs-previously-paid), silently
--   double-paying the earlier slice. Exactly-once is instead enforced in
--   depth: (1) enrollment skips any source payslip already covered by
--   arrears lines of a non-CANCELLED/non-REVERSED payout run (any run, not
--   just the current one); (2) recalculate deletes this run's lines first
--   then recomputes (loan-recovery revert precedent), and reverse deletes
--   them likewise, so re-enrollment after delete re-pays exactly once;
--   (3) the partial uniques above backstop concurrent writers.
--
-- Composite FKs: (tenant_id, payout_run_id) -> payroll_runs and
-- (tenant_id, employee_id) -> employee use the V2 (tenant_id, id) unique
-- indexes; (tenant_id, source_payslip_id) -> payroll_payslips and
-- (tenant_id, revised_structure_id) -> payroll_salary_structures use the two
-- unique indexes created below. PostgreSQL checks a composite FK only when
-- BOTH columns are non-null, so NEW_JOINEE rows (source_payslip_id NULL)
-- are unaffected (same behaviour relied on by V4 template_id).
--
-- Prerequisites: run as table owner (or superuser). Deploy contract:
-- Hibernate `validate` requires this migration applied together with the
-- PayrollArrearsLine entity. Entity @Column shapes mirror this DDL exactly
-- (varchar(255) defaults, numeric(14,2), timestamp(6), TEXT).
-- =============================================================================

-- ----------------------------------------------------------------------------
-- 0. FK targets on pre-existing tables (V2 indexed only some payroll tables)
-- ----------------------------------------------------------------------------
CREATE UNIQUE INDEX uq_payroll_payslips_tenant_id ON payroll_payslips (tenant_id, id);
CREATE UNIQUE INDEX uq_payroll_salary_structures_tenant_id ON payroll_salary_structures (tenant_id, id);

-- ----------------------------------------------------------------------------
-- 1. payroll_arrears_lines (one table: component rows + __STATUTORY__ row)
-- ----------------------------------------------------------------------------
create table payroll_arrears_lines (
    id                      varchar(255) NOT NULL,
    tenant_id               varchar(255) NOT NULL,
    employee_id             varchar(255) NOT NULL,
    payout_run_id           varchar(255) NOT NULL,
    source_payslip_id       varchar(255),
    revised_structure_id    varchar(255),
    period_year             integer      NOT NULL,
    period_month            integer      NOT NULL
        CHECK (period_month BETWEEN 1 AND 12),
    kind                    varchar(255) NOT NULL DEFAULT 'REVISION'
        CHECK (kind IN ('REVISION', 'NEW_JOINEE')),
    component_key           varchar(255) NOT NULL,
    category                varchar(255) NOT NULL,
    finalized_amount        numeric(14,2) NOT NULL DEFAULT 0,
    revised_amount          numeric(14,2) NOT NULL DEFAULT 0,
    delta_amount            numeric(14,2) NOT NULL DEFAULT 0,
    statutory_deltas_json   TEXT,
    created_at              timestamp(6) NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT fk_payroll_arrears_lines_payout_run_tenant
        FOREIGN KEY (tenant_id, payout_run_id) REFERENCES payroll_runs (tenant_id, id),
    CONSTRAINT fk_payroll_arrears_lines_employee_tenant
        FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id),
    CONSTRAINT fk_payroll_arrears_lines_source_payslip_tenant
        FOREIGN KEY (tenant_id, source_payslip_id) REFERENCES payroll_payslips (tenant_id, id),
    CONSTRAINT fk_payroll_arrears_lines_revised_structure_tenant
        FOREIGN KEY (tenant_id, revised_structure_id) REFERENCES payroll_salary_structures (tenant_id, id)
);
CREATE UNIQUE INDEX uq_payroll_arrears_lines_tenant_id ON payroll_arrears_lines (tenant_id, id);

-- Double-pay guards (see header rationale). Partial because Postgres unique
-- indexes treat NULLs as distinct and new-joinee rows carry no source payslip.
CREATE UNIQUE INDEX uq_payroll_arrears_source_payout_component
    ON payroll_arrears_lines (tenant_id, source_payslip_id, payout_run_id, component_key, category)
    WHERE source_payslip_id IS NOT NULL;
CREATE UNIQUE INDEX uq_payroll_arrears_employee_payout_period_component
    ON payroll_arrears_lines (tenant_id, employee_id, payout_run_id, period_year, period_month, component_key, category)
    WHERE source_payslip_id IS NULL;

CREATE INDEX idx_payroll_arrears_tenant_payout_run
    ON payroll_arrears_lines (tenant_id, payout_run_id);
CREATE INDEX idx_payroll_arrears_tenant_source_payslip
    ON payroll_arrears_lines (tenant_id, source_payslip_id) WHERE source_payslip_id IS NOT NULL;
CREATE INDEX idx_payroll_arrears_tenant_employee_period
    ON payroll_arrears_lines (tenant_id, employee_id, period_year, period_month);

-- ----------------------------------------------------------------------------
-- 2. RLS: ENABLE + FORCE + deny-by-default policy + grants (V2/V12/V13 pattern)
-- ----------------------------------------------------------------------------
ALTER TABLE payroll_arrears_lines ENABLE ROW LEVEL SECURITY;
ALTER TABLE payroll_arrears_lines FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_payroll_arrears_lines ON payroll_arrears_lines
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_arrears_lines TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_arrears_lines TO workzenhr_platform;
