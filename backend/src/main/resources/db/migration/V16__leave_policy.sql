-- =============================================================================
-- V16: Leave policy layer (eligibility, sandwich, encashment, carry-forward
-- expiry, blackout dates, half-day, exceed-balance behaviour)
-- =============================================================================
-- Additive; V1__baseline.sql stays frozen, V2/V12 RLS conventions reused.
-- Ledger remains the append-only source of truth: carry-forward expiry writes
-- EXPIRED ledger entries (bucket=CARRY_FORWARD) and balance computation
-- subtracts them from the computed carry-forward allowance.
--
-- Defaults preserve pre-V16 behaviour exactly:
--   sandwich_policy = 'NONE'      (weekly-offs excluded, holidays NOT counted
--                                  and NOT excluded from the base count --
--                                  the pre-V16 semantics, where holiday
--                                  exclusion was deferred)
--   allow_negative_balance = false (paid requests exceeding the allowance
--                                  are blocked, as before)
--   encashment_eligible = false    (no type is encashable until opted in;
--                                  the legacy FNF encashment port is
--                                  untouched by this migration)
--   half_day = false on existing requests (whole-day requests)
-- Integer day columns become numeric(14,2) so half-days (0.5) can be stored;
-- the ledger already used numeric(14,2).
-- =============================================================================

-- ----------------------------------------------------------------------------
-- 1. leave_type policy columns
-- ----------------------------------------------------------------------------
ALTER TABLE leave_type
    ADD COLUMN IF NOT EXISTS eligibility_json text,
    ADD COLUMN IF NOT EXISTS sandwich_policy varchar(32) NOT NULL DEFAULT 'NONE',
    ADD COLUMN IF NOT EXISTS sandwich_max_days integer,
    ADD COLUMN IF NOT EXISTS encashment_eligible boolean NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS encashment_min_balance_days numeric(14,2),
    ADD COLUMN IF NOT EXISTS encashment_max_days numeric(14,2),
    ADD COLUMN IF NOT EXISTS carry_forward_expiry_months integer,
    ADD COLUMN IF NOT EXISTS allow_negative_balance boolean NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS future_accrual_adjust boolean NOT NULL DEFAULT false;

ALTER TABLE leave_type
    ADD CONSTRAINT leave_type_sandwich_policy_check
        CHECK (sandwich_policy IN ('NONE', 'INCLUDE_WEEKENDS', 'INCLUDE_HOLIDAYS', 'INCLUDE_BOTH')),
    ADD CONSTRAINT leave_type_sandwich_max_days_check
        CHECK (sandwich_max_days IS NULL OR sandwich_max_days >= 0),
    ADD CONSTRAINT leave_type_encashment_days_check
        CHECK ((encashment_min_balance_days IS NULL OR encashment_min_balance_days >= 0)
           AND (encashment_max_days IS NULL OR encashment_max_days >= 0)),
    ADD CONSTRAINT leave_type_carry_forward_expiry_check
        CHECK (carry_forward_expiry_months IS NULL OR carry_forward_expiry_months >= 0);

-- ----------------------------------------------------------------------------
-- 2. Fractional days (half-day leave) + half-day flag on requests
-- ----------------------------------------------------------------------------
ALTER TABLE leave_balance
    ALTER COLUMN used TYPE numeric(14,2) USING used::numeric(14,2),
    ALTER COLUMN pending TYPE numeric(14,2) USING pending::numeric(14,2),
    ALTER COLUMN carried_forward TYPE numeric(14,2) USING carried_forward::numeric(14,2);

ALTER TABLE leave_request
    ALTER COLUMN days TYPE numeric(14,2) USING days::numeric(14,2),
    ADD COLUMN IF NOT EXISTS half_day boolean NOT NULL DEFAULT false;

ALTER TABLE leave_request_segment
    ALTER COLUMN days TYPE numeric(14,2) USING days::numeric(14,2);

-- ----------------------------------------------------------------------------
-- 3. leave_blackout (restricted date ranges; leave_type_id NULL = all types)
-- ----------------------------------------------------------------------------
CREATE TABLE leave_blackout (
    id            varchar(255) NOT NULL,
    tenant_id     varchar(255) NOT NULL,
    leave_type_id varchar(255),
    date_from     varchar(255) NOT NULL,
    date_to       varchar(255) NOT NULL,
    reason        varchar(255),
    created_at    timestamptz  NOT NULL DEFAULT now(),
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT fk_leave_blackout_leave_type_tenant
        FOREIGN KEY (tenant_id, leave_type_id) REFERENCES leave_type (tenant_id, id),
    CONSTRAINT leave_blackout_range_check CHECK (date_from <= date_to)
);
CREATE UNIQUE INDEX uq_leave_blackout_tenant_id ON leave_blackout (tenant_id, id);
CREATE INDEX idx_leave_blackout_tenant_type_range
    ON leave_blackout (tenant_id, leave_type_id, date_from, date_to);

-- ----------------------------------------------------------------------------
-- 4. RLS: ENABLE + FORCE + deny-by-default policy + grants (V2/V12 pattern)
-- ----------------------------------------------------------------------------
ALTER TABLE leave_blackout ENABLE ROW LEVEL SECURITY;
ALTER TABLE leave_blackout FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_leave_blackout ON leave_blackout
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON leave_blackout TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON leave_blackout TO workzenhr_platform;
