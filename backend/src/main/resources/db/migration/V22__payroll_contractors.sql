-- =============================================================================
-- WorkZenHR -- V22: Payroll contractors (Wave R4 foundation slice)
-- =============================================================================
-- Additive only; V1__baseline.sql stays frozen, V2/V12/V13/V17 RLS +
-- composite-FK conventions reused. Two new tenant tables (ENABLE + FORCE RLS
-- deny-by-default policy + CRUD grants):
--
--   payroll_contractor         contractor master profile (separate from the
--                              employee table by design — contractors are
--                              not employees: no salary structure, no leave,
--                              no attendance; they are paid a flat monthly
--                              rate with §393/194J TDS, §3 below).
--   payroll_contractor_payslip one generated payslip per contractor per
--                              period, optionally attached to a payroll run.
--
-- Zoho parity (ZOHO_GAP_ANALYSIS_DEC2026 Y14 / §3): contractor profiles
-- (pay rate, contract end, reporting manager, portal email), auto-TDS
-- §393/194J (Technical 2% / Professional 10%, None at/below ₹50,000/yr),
-- optional EPF/ESI enrolment, unified employee+contractor runs, off-cycle
-- contractor payouts, reports filtered by worker type. This slice lands the
-- master + calculator + one generated payslip per period; portal access,
-- People sync, off-cycle payout runs and the reports filter are deferred
-- (see the "Deferred" note) — NOT faked.
--
-- Bank details: the full account number is stored (RLS-protected tenant
-- table, app/platform grants only) because disbursement needs it;
-- `bank_account_last4` is the DERIVED display column (last 4 chars of the
-- account number, written by the service on create/update) and is the only
-- account fragment API responses expose. IFSC has no display constraint
-- beyond being stored alongside.
--
-- ----------------------------------------------------------------------------
-- 1. STATUTORY LABELS (§393 = former §194J)
-- ----------------------------------------------------------------------------
-- The Income-tax Act 2025 renumbers §194J to §393 from TY 2026-27 (§6a of
-- the gap analysis). `tds_section` values keep the familiar `*_194J` label
-- because TDS challans/returns still speak of §194J; the current-law
-- citation is §393. `tds_rate_override` is a fraction (0.05 = 5%) matching
-- the employee-engine rate convention; NULL = use the section rate.
-- Calculator semantics (ContractorTdsCalculator): NONE -> no TDS; annualized
-- pay (monthly rate x 12) at/below ₹50,000 -> no TDS regardless of section
-- or override; above that the flat rate applies to the FULL monthly gross.
--
-- ----------------------------------------------------------------------------
-- 2. UNIQUE-GUARD DESIGN (payslips)
-- ----------------------------------------------------------------------------
-- payroll_contractor_payslip carries UNIQUE (tenant_id, contractor_id,
-- period_year, period_month) UNCONDITIONALLY for generated payslips:
-- exactly one generated contractor payslip per contractor per period across
-- ANY run (a second regular run for the same period, or the unified-run
-- hook re-running, must not double-pay). `payroll_run_id` is nullable
-- (a payslip generated outside a run carries no run today) — the period
-- unique still applies to such rows because it does not mention the run.
-- Consequence, accepted for this foundation slice: an off-cycle contractor
-- payout in a month that already has a generated payslip cannot be stored
-- under this key. Off-cycle contractor runs are explicitly deferred (Zoho
-- parity follow-up); the future migration adds a run-kind discriminator
-- (or moves the discriminator into the unique key) before enabling them.
-- Recalculation of a run deletes that run's contractor payslips first
-- (integrator hook, see ContractorServiceImpl javadoc), then regenerates —
-- delete + re-insert keeps amounts correct under changed rates/profiles.
--
-- ----------------------------------------------------------------------------
-- 3. REFERENCES (soft vs composite FK)
-- ----------------------------------------------------------------------------
-- (tenant_id, contractor_id) -> payroll_contractor and (tenant_id,
-- payroll_run_id) -> payroll_runs and (tenant_id, manager_employee_id) ->
-- employee use the V2 (tenant_id, id) unique indexes (the payslip's FKs only
-- check when both columns are non-null, so run-less payslips and
-- manager-less contractors are unaffected). department_id / designation_id
-- stay SOFT references (free text ids, deliberately unconstrained in V3 for
-- the whole department/designation family — lengths/ownership differ); the
-- reporting line is recorded, never enforced here.
--
-- ----------------------------------------------------------------------------
-- 4. DEFERRED (honest, not stubbed into columns)
-- ----------------------------------------------------------------------------
-- * Contractor portal access: `portal_email` is stored only; no login,
--   session or payslip self-view exists for contractors in this slice.
-- * Zoho People sync: no sync fields/jobs; the profile is payroll-owned.
-- * Off-cycle contractor payout runs: blocked by design §2 above until a
--   discriminator migration lands; the calculator is amount-agnostic and
--   reusable for an off-cycle gross when that lands.
-- * Reports worker-type filter / unified-run totals columns on
--   payroll_runs: run totals merging is the computeRun integrator's hook
--   (documented on ContractorServiceImpl); this migration adds no run
--   columns.
--
-- Prerequisites: run as table owner (or superuser). Deploy contract:
-- Hibernate `validate` requires this migration applied together with the
-- PayrollContractor / PayrollContractorPayslip entities. Entity @Column
-- shapes mirror this DDL exactly (varchar(255) defaults, numeric(14,2) /
-- numeric(14,4) for the TDS-rate fraction, timestamp(6), date).
-- =============================================================================

-- ----------------------------------------------------------------------------
-- 1. payroll_contractor (contractor master profile)
-- ----------------------------------------------------------------------------
create table payroll_contractor (
    id                      varchar(255) NOT NULL,
    tenant_id               varchar(255) NOT NULL,
    contractor_code         varchar(255) NOT NULL,
    name                    varchar(255) NOT NULL,
    email                   varchar(255),
    phone                   varchar(255),
    pan                     varchar(255),
    bank_account_number     varchar(255),
    bank_account_last4      varchar(255),
    bank_ifsc               varchar(255),
    bank_name               varchar(255),
    pay_rate_monthly        numeric(14,2) NOT NULL DEFAULT 0,
    payment_method          varchar(255) NOT NULL DEFAULT 'BANK_TRANSFER'
        CHECK (payment_method IN ('BANK_TRANSFER', 'CASH', 'CHEQUE', 'MANUAL')),
    -- §393 (former §194J): NONE / TECHNICAL_194J (2%) / PROFESSIONAL_194J (10%).
    tds_section             varchar(255) NOT NULL DEFAULT 'NONE'
        CHECK (tds_section IN ('NONE', 'TECHNICAL_194J', 'PROFESSIONAL_194J')),
    tds_rate_override       numeric(14,4),
    epf_enabled             boolean      NOT NULL DEFAULT false,
    esi_enabled             boolean      NOT NULL DEFAULT false,
    uan                     varchar(255),
    esi_number              varchar(255),
    department_id           varchar(255),
    designation_id          varchar(255),
    manager_employee_id     varchar(255),
    contract_start          date,
    contract_end            date,
    status                  varchar(255) NOT NULL DEFAULT 'ACTIVE'
        CHECK (status IN ('ACTIVE', 'ENDED')),
    portal_email            varchar(255),
    created_at              timestamp(6) NOT NULL DEFAULT now(),
    updated_at              timestamp(6) NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT uq_payroll_contractor_tenant_code
        UNIQUE (tenant_id, contractor_code),
    CONSTRAINT fk_payroll_contractor_manager_tenant
        FOREIGN KEY (tenant_id, manager_employee_id) REFERENCES employee (tenant_id, id)
);
CREATE UNIQUE INDEX uq_payroll_contractor_tenant_id ON payroll_contractor (tenant_id, id);
CREATE INDEX idx_payroll_contractor_tenant_status
    ON payroll_contractor (tenant_id, status);
CREATE INDEX idx_payroll_contractor_tenant_contract_end
    ON payroll_contractor (tenant_id, contract_end);

-- ----------------------------------------------------------------------------
-- 2. payroll_contractor_payslip (one generated payslip per contractor/period)
-- ----------------------------------------------------------------------------
create table payroll_contractor_payslip (
    id                      varchar(255) NOT NULL,
    tenant_id               varchar(255) NOT NULL,
    contractor_id           varchar(255) NOT NULL,
    payroll_run_id          varchar(255),
    period_year             integer      NOT NULL,
    period_month            integer      NOT NULL
        CHECK (period_month BETWEEN 1 AND 12),
    gross                   numeric(14,2) NOT NULL DEFAULT 0,
    tds                     numeric(14,2) NOT NULL DEFAULT 0,
    -- Fraction actually applied (0 when exempt/NONE), for audit of the
    -- rate in force at generation time; contractor profile edits later
    -- never rewrite generated payslips.
    tds_rate_applied        numeric(14,4) NOT NULL DEFAULT 0,
    pf_employee             numeric(14,2) NOT NULL DEFAULT 0,
    esi_employee            numeric(14,2) NOT NULL DEFAULT 0,
    total_deductions        numeric(14,2) NOT NULL DEFAULT 0,
    net                     numeric(14,2) NOT NULL DEFAULT 0,
    employer_pf             numeric(14,2) NOT NULL DEFAULT 0,
    employer_esi            numeric(14,2) NOT NULL DEFAULT 0,
    edli                    numeric(14,2) NOT NULL DEFAULT 0,
    payment_status          varchar(255) NOT NULL DEFAULT 'PENDING'
        CHECK (payment_status IN ('PENDING', 'PAID', 'FAILED', 'SKIPPED')),
    paid_date               date,
    created_at              timestamp(6) NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT uq_payroll_contractor_payslip_tenant_contractor_period
        UNIQUE (tenant_id, contractor_id, period_year, period_month),
    CONSTRAINT fk_payroll_contractor_payslip_contractor_tenant
        FOREIGN KEY (tenant_id, contractor_id) REFERENCES payroll_contractor (tenant_id, id),
    CONSTRAINT fk_payroll_contractor_payslip_run_tenant
        FOREIGN KEY (tenant_id, payroll_run_id) REFERENCES payroll_runs (tenant_id, id)
);
CREATE UNIQUE INDEX uq_payroll_contractor_payslip_tenant_id
    ON payroll_contractor_payslip (tenant_id, id);
CREATE INDEX idx_payroll_contractor_payslip_tenant_run
    ON payroll_contractor_payslip (tenant_id, payroll_run_id);
CREATE INDEX idx_payroll_contractor_payslip_tenant_period
    ON payroll_contractor_payslip (tenant_id, period_year, period_month);

-- ----------------------------------------------------------------------------
-- 3. RLS: ENABLE + FORCE + deny-by-default policy + grants (V2/V12/V17 pattern)
-- ----------------------------------------------------------------------------
ALTER TABLE payroll_contractor ENABLE ROW LEVEL SECURITY;
ALTER TABLE payroll_contractor FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_payroll_contractor ON payroll_contractor
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE payroll_contractor_payslip ENABLE ROW LEVEL SECURITY;
ALTER TABLE payroll_contractor_payslip FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_payroll_contractor_payslip ON payroll_contractor_payslip
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_contractor TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_contractor_payslip TO workzenhr_app;

GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_contractor TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_contractor_payslip TO workzenhr_platform;
