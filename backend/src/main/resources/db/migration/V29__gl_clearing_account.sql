-- =============================================================================
-- WorkZenHR -- V29: Payroll GL accrual timing + bank-clearing mapping (T10)
-- =============================================================================
-- Additive only; V1__baseline.sql stays frozen, V21/V27 conventions reused
-- (lowercase create table, ENABLE+FORCE RLS, grants). Two changes:
--
--   1. payroll_gl_config: ONE row per tenant carrying the tenant-level GL
--      overrides for payroll journal generation:
--        - clearing_account_code/name: the bank-clearing account credited
--          with net pay. When a row exists it overrides BOTH the builder
--          default code (SALARY_PAYABLE_NET) and its default display name
--          on the net-pay clearing line (name NULL = builder chart name
--          for the code, else the code itself). Per-component GL mappings
--          (V21 gl_*_account on payroll_salary_components) never apply to
--          the net clearing line, before or after this migration.
--        - accrual_default: when true, generating a journal WITHOUT an
--          explicit timing posts on ACCRUAL basis (journal dated the last
--          day of the run period month). false/absent row = CASH basis
--          (journal dated paidAt, fallback generation date). The markPaid
--          hook calls the legacy 4-arg overload and always posts CASH.
--      tenant_id is the PRIMARY KEY (one row per tenant by construction);
--      PUT /tenant/payroll/gl-config upserts on it.
--
--   2. payroll_journal.timing: 'CASH' | 'ACCRUAL' basis of the posting,
--      NOT NULL DEFAULT 'CASH' so every pre-V29 journal reads CASH and the
--      CHECK keeps the basis closed. Additive response field `timing`.
--
-- Prerequisites: Flyway runs versions in order (V21's payroll_journal
-- exists). Hibernate `validate` deploy contract: applied together with
-- the PayrollGlConfig / PayrollJournal entities (varchar(255), boolean).
-- =============================================================================

create table payroll_gl_config (
    tenant_id             varchar(255) NOT NULL,
    clearing_account_code varchar(255) NOT NULL,
    clearing_account_name varchar(255),
    accrual_default       boolean      NOT NULL DEFAULT false,
    PRIMARY KEY (tenant_id)
);

ALTER TABLE payroll_journal
    ADD COLUMN IF NOT EXISTS timing varchar(255) NOT NULL DEFAULT 'CASH';
ALTER TABLE payroll_journal
    ADD CONSTRAINT chk_payroll_journal_timing
        CHECK (timing IN ('CASH', 'ACCRUAL'));

-- ----------------------------------------------------------------------------
-- RLS: ENABLE + FORCE + deny-by-default policy + grants (V21/V27 pattern)
-- ----------------------------------------------------------------------------
ALTER TABLE payroll_gl_config ENABLE ROW LEVEL SECURITY;
ALTER TABLE payroll_gl_config FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_payroll_gl_config ON payroll_gl_config
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_gl_config TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_gl_config TO workzenhr_platform;
