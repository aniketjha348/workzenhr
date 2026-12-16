-- =============================================================================
-- WorkZenHR -- V27: Payroll arrears per-source deferral (S5)
-- =============================================================================
-- Additive only; V1__baseline.sql stays frozen, V17/V24 conventions reused
-- (lowercase create table, composite tenant FK, ENABLE+FORCE RLS, grants).
-- One new tenant table:
--
--   payroll_arrears_deferral
--       Postpones ONE source payslip's revision arrears until a payout
--       period. `deferred_until_year/month` is the FIRST ELIGIBLE payout
--       period (inclusive): enrollment skips the source while the payout
--       period is strictly before it and enrolls at/after it. When an
--       eligible source's arrears lines persist, the deferral row is
--       deleted in the same transaction (consumed -- see
--       PayrollArrearsAssembler). Re-posting for the same source UPSERTS
--       on (tenant_id, source_payslip_id): same row id, new until/reason/
--       actor, updated_at bumped. DELETE (revert) re-enables enrollment
--       at the next payout immediately.
--
-- Composite FK: (tenant_id, source_payslip_id) -> payroll_payslips uses
-- the (tenant_id, id) unique index created by V17
-- (uq_payroll_payslips_tenant_id), so a cross-tenant source payslip is
-- rejected with 23503 at the database as well as by the API's
-- tenant-scoped lookup (404).
--
-- Access path: JDBC in PayrollArrearsAssembler (this slice ships no JPA
-- entity for the table); Hibernate `validate` governs entity tables only,
-- so the extra table is inert to validation and SchemaBaseline's
-- entity-table scan. RLS below is load-bearing regardless: every read/
-- write is tenant-policy scoped.
--
-- Prerequisites: Flyway runs versions in order, so V17's FK-target index
-- on payroll_payslips already exists when V27 applies.
-- =============================================================================

create table payroll_arrears_deferral (
    id                      varchar(255) NOT NULL,
    tenant_id               varchar(255) NOT NULL,
    source_payslip_id       varchar(255) NOT NULL,
    deferred_until_year     integer      NOT NULL,
    deferred_until_month    integer      NOT NULL
        CHECK (deferred_until_month BETWEEN 1 AND 12),
    reason                  text,
    created_by              varchar(255),
    created_at              timestamp(6) NOT NULL DEFAULT now(),
    updated_at              timestamp(6) NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT fk_payroll_arrears_deferral_source_payslip_tenant
        FOREIGN KEY (tenant_id, source_payslip_id) REFERENCES payroll_payslips (tenant_id, id),
    CONSTRAINT uk_payroll_arrears_deferral_tenant_source
        UNIQUE (tenant_id, source_payslip_id)
);
CREATE UNIQUE INDEX uq_payroll_arrears_deferral_tenant_id
    ON payroll_arrears_deferral (tenant_id, id);
CREATE INDEX idx_payroll_arrears_deferral_tenant_until
    ON payroll_arrears_deferral (tenant_id, deferred_until_year, deferred_until_month);

-- ----------------------------------------------------------------------------
-- RLS: ENABLE + FORCE + deny-by-default policy + grants (V17/V24 pattern)
-- ----------------------------------------------------------------------------
ALTER TABLE payroll_arrears_deferral ENABLE ROW LEVEL SECURITY;
ALTER TABLE payroll_arrears_deferral FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_payroll_arrears_deferral ON payroll_arrears_deferral
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_arrears_deferral TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_arrears_deferral TO workzenhr_platform;
