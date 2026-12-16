-- =============================================================================
-- WorkZenHR -- V21: Payroll GL journals (Zoho Y13 foundation slice, R3)
-- =============================================================================
-- Additive only; V1__baseline.sql stays frozen, V17/V12/V13 RLS + composite-FK
-- conventions reused. This migration adds:
--   1. gl_expense_account / gl_liability_account (nullable varchar) on
--      payroll_salary_components: per-component GL mapping. NULL means "use
--      the builder default account" (see PayrollJournalBuilder chart); the
--      mapping is honoured when a journal is generated for a PAID/LOCKED run.
--   2. payroll_journal: one POSTED double-entry header per payroll run
--      (unique per (tenant_id, payroll_run_id); regeneration deletes the old
--      header + lines in the generating transaction, mirroring the arrears /
--      loan-recovery delete-then-regenerate precedent).
--   3. payroll_journal_line: debit/credit lines. employee_id NULL means the
--      line is a run-level total; a non-NULL employee_id means the journal
--      was generated at employee level. component_key is NULL only for the
--      net-pay clearing line (SALARY_PAYABLE_NET).
--
-- GENERATED-BY guarantee (service + builder, DB backstop here): totals are
-- balanced -- payroll_journal CHECK (total_debit = total_credit) and per-line
-- CHECKs (exactly one side non-zero, both non-negative). The builder throws
-- before any row is written when debits != credits or a payslip's buckets do
-- not tie (gross - deductions = net); an unbalanced journal can never persist.
--
-- Composite FKs: (tenant_id, payroll_run_id) -> payroll_runs and
-- (tenant_id, journal_id) -> payroll_journal use the V2/V21 (tenant_id, id)
-- unique indexes; (tenant_id, employee_id) -> employee is checked only when
-- employee_id is non-null (Postgres skips composite FKs with a NULL part), so
-- run-level lines are unaffected. payroll_runs (tenant_id, id) already exists
-- from V2.
--
-- Prerequisites: run as table owner (or superuser). Deploy contract:
-- Hibernate `validate` requires this migration applied together with the
-- PayrollJournal / PayrollJournalLine / SalaryComponent entities. Entity
-- @Column shapes mirror this DDL exactly (varchar(255), numeric(14,2), date,
-- timestamp(6)).
-- =============================================================================

-- ----------------------------------------------------------------------------
-- 1. Per-component GL mapping on the salary component catalogue (additive)
-- ----------------------------------------------------------------------------
ALTER TABLE payroll_salary_components ADD COLUMN IF NOT EXISTS gl_expense_account varchar(255);
ALTER TABLE payroll_salary_components ADD COLUMN IF NOT EXISTS gl_liability_account varchar(255);

-- ----------------------------------------------------------------------------
-- 2. payroll_journal (one POSTED journal per run)
-- ----------------------------------------------------------------------------
create table payroll_journal (
    id             varchar(255) NOT NULL,
    tenant_id      varchar(255) NOT NULL,
    payroll_run_id varchar(255) NOT NULL,
    journal_date   date         NOT NULL,
    narration      varchar(255),
    total_debit    numeric(14,2) NOT NULL DEFAULT 0,
    total_credit   numeric(14,2) NOT NULL DEFAULT 0,
    created_by     varchar(255),
    status         varchar(255) NOT NULL DEFAULT 'POSTED'
        CHECK (status IN ('POSTED')),
    created_at     timestamp(6) NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT chk_payroll_journal_totals_nonneg
        CHECK (total_debit >= 0 AND total_credit >= 0),
    CONSTRAINT chk_payroll_journal_balanced
        CHECK (total_debit = total_credit),
    CONSTRAINT fk_payroll_journal_payroll_run_tenant
        FOREIGN KEY (tenant_id, payroll_run_id) REFERENCES payroll_runs (tenant_id, id)
);
CREATE UNIQUE INDEX uq_payroll_journal_tenant_id ON payroll_journal (tenant_id, id);
CREATE UNIQUE INDEX uq_payroll_journal_tenant_run ON payroll_journal (tenant_id, payroll_run_id);
CREATE INDEX idx_payroll_journal_tenant_date ON payroll_journal (tenant_id, journal_date DESC);

-- ----------------------------------------------------------------------------
-- 3. payroll_journal_line (double-entry lines; employee_id NULL = run total)
-- ----------------------------------------------------------------------------
create table payroll_journal_line (
    id            varchar(255) NOT NULL,
    tenant_id     varchar(255) NOT NULL,
    journal_id    varchar(255) NOT NULL,
    account_code  varchar(255) NOT NULL,
    account_name  varchar(255),
    debit         numeric(14,2) NOT NULL DEFAULT 0,
    credit        numeric(14,2) NOT NULL DEFAULT 0,
    component_key varchar(255),
    employee_id   varchar(255),
    sort_order    integer      NOT NULL DEFAULT 0,
    created_at    timestamp(6) NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT chk_payroll_journal_line_nonneg
        CHECK (debit >= 0 AND credit >= 0),
    CONSTRAINT chk_payroll_journal_line_one_side
        CHECK ((debit = 0 OR credit = 0) AND debit + credit > 0),
    CONSTRAINT fk_payroll_journal_line_journal_tenant
        FOREIGN KEY (tenant_id, journal_id) REFERENCES payroll_journal (tenant_id, id),
    CONSTRAINT fk_payroll_journal_line_employee_tenant
        FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id)
);
CREATE UNIQUE INDEX uq_payroll_journal_line_tenant_id ON payroll_journal_line (tenant_id, id);
CREATE INDEX idx_payroll_journal_line_tenant_journal_order
    ON payroll_journal_line (tenant_id, journal_id, sort_order);
CREATE INDEX idx_payroll_journal_line_tenant_employee
    ON payroll_journal_line (tenant_id, employee_id) WHERE employee_id IS NOT NULL;

-- ----------------------------------------------------------------------------
-- 4. RLS: ENABLE + FORCE + deny-by-default policy + grants (V17 pattern)
-- ----------------------------------------------------------------------------
ALTER TABLE payroll_journal ENABLE ROW LEVEL SECURITY;
ALTER TABLE payroll_journal FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_payroll_journal ON payroll_journal
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE payroll_journal_line ENABLE ROW LEVEL SECURITY;
ALTER TABLE payroll_journal_line FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_payroll_journal_line ON payroll_journal_line
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_journal TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_journal_line TO workzenhr_app;

GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_journal TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_journal_line TO workzenhr_platform;
