-- =============================================================================
-- WorkZenHR -- V30: contractor portal token expiry + 26Q challan register (T3)
-- =============================================================================
-- Additive only; V1__baseline.sql stays frozen, V22/V25 contractor conventions
-- reused (lowercase create table, ENABLE+FORCE RLS deny-by-default policy,
-- CRUD grants to workzenhr_app / workzenhr_platform).
--
-- ----------------------------------------------------------------------------
-- 1. PORTAL TOKEN EXPIRY (payroll_contractor.portal_token_expires_at)
-- ----------------------------------------------------------------------------
-- Wave S2 (V25) minted contractor portal tokens with NO expiry: a minted
-- token lived forever until rotated. V30 adds `portal_token_expires_at
-- timestamptz NULL`:
--   * NULL = never expires. This is the LEGACY state: every token minted
--     before V30 (and every row that never minted) keeps working exactly as
--     before — no forced rotation on deploy.
--   * Non-null = the instant the current token stops working. Mint/rotate
--     (ContractorServiceImpl.mintPortalTokenForActor) always sets
--     now + PORTAL_TOKEN_TTL_DAYS (90 days, ContractorPortalTokens — the
--     single documented source) together with the new hash; the public
--     self-view answers the same generic 403 for an expired token as for a
--     wrong/burned one (no oracle: expiry is indistinguishable from a bad
--     token to the caller).
-- The column inherits payroll_contractor's V22 RLS/grants; no policy change.
ALTER TABLE payroll_contractor
    ADD COLUMN portal_token_expires_at timestamptz;

-- ----------------------------------------------------------------------------
-- 2. contractor_tds_challan (26Q challan register for contractor TDS)
-- ----------------------------------------------------------------------------
-- One row per TDS challan deposited against contractor (§393/194J) TDS,
-- mirroring the salary register's shape (payroll_tds_challans, V1 +
-- TdsChallanServiceImpl rules) scoped to contractors:
--   * fy_label + quarter identify the deposit quarter in FINANCIAL-YEAR
--     terms (Indian FY Apr–Mar, exactly like the salary TDS returns):
--     FY2026-27 Q1 = Apr–Jun 2026, Q4 = Jan–Mar 2027. `fy_label` is the
--     'YYYY-YY' label ('2026-27') validated by CHECK + service; `quarter`
--     is 1..4 (CHECK). Payslip period_year/period_month (calendar) map into
--     this via the FinancialYear calculator (Apr2026 -> 2026-27 Q1,
--     Jan2027 -> 2026-27 Q4) in ContractorTdsServiceImpl's summary.
--   * challan_serial is unique per (tenant_id, fy_label, quarter) among
--     LIVE rows — the salary precedent's service-level 409 rule, here also
--     enforced by the database via the partial unique index below (the
--     WHERE deleted_at IS NULL half mirrors the V25 partial-index pattern
--     and the salary register's soft-delete semantics: a soft-deleted
--     serial may be recorded again). JPA cannot express a partial index,
--     so the entity carries no @UniqueConstraint (V25 payslip precedent).
--   * `amount` is the TDS principal deposited; `interest` (late-deposit
--     interest) is tracked separately and never counted as TDS deposited
--     (the salary TdsReturnServiceImpl precedent sums principal only).
--   * payment_method is free-form/nullable (how the deposit was paid:
--     e-pay/cheque/...); created_by is the recording actor (session email).
--   * NO FVU/NSDL file generation: this register + the quarterly summary
--     (deducted vs deposited) are the deliverable; 26Q file generation is
--     explicitly NOT implemented (mirrors the salary TdsReturnService
--     honesty note).
create table contractor_tds_challan (
    id              varchar(255) NOT NULL,
    tenant_id       varchar(255) NOT NULL,
    fy_label        varchar(255) NOT NULL
        CHECK (fy_label ~ '^[0-9]{4}-[0-9]{2}$'),
    quarter         integer      NOT NULL
        CHECK (quarter BETWEEN 1 AND 4),
    challan_serial  varchar(255) NOT NULL,
    bsr_code        varchar(255),
    challan_date    date,
    amount          numeric(14,2) NOT NULL DEFAULT 0
        CHECK (amount >= 0),
    interest        numeric(14,2) NOT NULL DEFAULT 0
        CHECK (interest >= 0),
    payment_method  varchar(255),
    created_by      varchar(255),
    created_at      timestamp(6) NOT NULL DEFAULT now(),
    updated_at      timestamp(6) NOT NULL DEFAULT now(),
    deleted_at      timestamp(6),
    PRIMARY KEY (id)
);
CREATE UNIQUE INDEX uq_contractor_tds_challan_tenant_id
    ON contractor_tds_challan (tenant_id, id);
CREATE UNIQUE INDEX uq_contractor_tds_challan_tenant_fy_quarter_serial
    ON contractor_tds_challan (tenant_id, fy_label, quarter, challan_serial)
    WHERE deleted_at IS NULL;
CREATE INDEX idx_contractor_tds_challan_tenant_fy_quarter
    ON contractor_tds_challan (tenant_id, fy_label, quarter);

-- ----------------------------------------------------------------------------
-- 3. RLS: ENABLE + FORCE + deny-by-default policy + grants (V12/V22 pattern)
-- ----------------------------------------------------------------------------
ALTER TABLE contractor_tds_challan ENABLE ROW LEVEL SECURITY;
ALTER TABLE contractor_tds_challan FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_contractor_tds_challan ON contractor_tds_challan
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON contractor_tds_challan TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON contractor_tds_challan TO workzenhr_platform;

-- Deploy contract: Hibernate `validate` runs together with the updated
-- PayrollContractor (portal_token_expires_at timestamptz -> OffsetDateTime)
-- and the new ContractorTdsChallan entity (timestamp(6) columns mirror the
-- DDL exactly; the conditional unique is a partial index, not JPA-expressible).
