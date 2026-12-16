-- =============================================================================
-- WorkZenHR -- V13: Shift management depth (Zoho P6/P7/P8 slice, attendance-owned)
-- =============================================================================
-- Additive only; V1__baseline.sql stays frozen, V2/V7 RLS conventions reused.
--   1. shift gains management columns: shift_type, core working hours,
--      auto check-out mode/value, expected hours + half-day threshold,
--      weekly off days (integer[], mirroring tenant.weekly_off_days in V1).
--   2. shift_assignment: effective-dated assignments by employee or group
--      source (EMPLOYEE/DEPARTMENT/TEAM/LOCATION/DESIGNATION).
--   3. shift_swap_request: shift change / swap requests with a decision.
-- Both new tables: tenant_id + ENABLE/FORCE RLS deny-by-default policies +
-- CRUD grants to workzenhr_app / workzenhr_platform + composite
-- (tenant_id, parent) FKs where the parent is a single table.
--
-- Honest limits (documented, not faked):
--   * shift_assignment.source_id is polymorphic (its parent depends on
--     source_type), so no single FK can backstop it -- same deferred class as
--     the polymorphic ids in V3. employee_id mirrors source_id for EMPLOYEE
--     rows and carries the composite FK to employee; shift_id carries the
--     composite FK to shift. Group source ids are tenant-isolated by RLS and
--     validated by the service against the tenant's live shift; cross-module
--     existence of a department/team/location/designation id is enforced by
--     callers/imports, not by a cross-module FK here.
--   * Overlapping assignment windows are NOT DB-rejected: resolution order
--     (source precedence, then latest effective_from, then latest created_at)
--     is deterministic in ShiftAssignmentResolver, mirroring how overlapping
--     salary structures resolve. The CHECKs below only pin value shapes.
--   * shift_type is a classification of the shift template. Split/rotating
--     roster-pattern engines are a later slice; overnight behaviour continues
--     to derive from start/end times (end <= start), as before this migration.
-- =============================================================================

-- ----------------------------------------------------------------------------
-- 1. shift management columns (additive, defaults keep existing rows valid)
-- ----------------------------------------------------------------------------
ALTER TABLE shift ADD COLUMN IF NOT EXISTS shift_type varchar(255) NOT NULL DEFAULT 'FIXED';
ALTER TABLE shift ADD CONSTRAINT shift_shift_type_check
    CHECK (shift_type IN ('FIXED', 'FLEXIBLE', 'ROTATING', 'SPLIT', 'OVERNIGHT'));

ALTER TABLE shift ADD COLUMN IF NOT EXISTS core_start_time varchar(255);
ALTER TABLE shift ADD COLUMN IF NOT EXISTS core_end_time varchar(255);
ALTER TABLE shift ADD CONSTRAINT shift_core_hours_check
    CHECK (core_start_time IS NULL OR core_end_time IS NULL OR core_start_time <> core_end_time);

ALTER TABLE shift ADD COLUMN IF NOT EXISTS auto_check_out_mode varchar(255) NOT NULL DEFAULT 'NONE';
ALTER TABLE shift ADD CONSTRAINT shift_auto_check_out_mode_check
    CHECK (auto_check_out_mode IN ('NONE', 'FIXED_TIME', 'AFTER_DURATION', 'AT_SHIFT_END'));
-- auto_check_out_value semantics depend on the mode and are validated by the
-- service (FIXED_TIME -> "HH:MM", AFTER_DURATION -> minutes as text,
-- AT_SHIFT_END/NONE -> NULL); the DB pins the shape constraints that hold for
-- every mode.
ALTER TABLE shift ADD COLUMN IF NOT EXISTS auto_check_out_value varchar(255);
ALTER TABLE shift ADD CONSTRAINT shift_auto_check_out_value_check
    CHECK (
        (auto_check_out_mode IN ('NONE', 'AT_SHIFT_END') AND auto_check_out_value IS NULL)
        OR (auto_check_out_mode = 'FIXED_TIME' AND auto_check_out_value ~ '^([01][0-9]|2[0-3]):[0-5][0-9]$')
        OR (auto_check_out_mode = 'AFTER_DURATION' AND auto_check_out_value ~ '^[0-9]+$'
            AND auto_check_out_value::integer BETWEEN 1 AND 1440)
    );

ALTER TABLE shift ADD COLUMN IF NOT EXISTS expected_hours_minutes integer;
ALTER TABLE shift ADD COLUMN IF NOT EXISTS half_day_threshold_minutes integer;
ALTER TABLE shift ADD CONSTRAINT shift_expected_hours_check
    CHECK (expected_hours_minutes IS NULL OR expected_hours_minutes BETWEEN 1 AND 1440);
ALTER TABLE shift ADD CONSTRAINT shift_half_day_threshold_check
    CHECK (
        half_day_threshold_minutes IS NULL
        OR (half_day_threshold_minutes BETWEEN 1 AND 1440
            AND (expected_hours_minutes IS NULL
                 OR half_day_threshold_minutes <= expected_hours_minutes))
    );

-- Mirrors tenant.weekly_off_days (V1): weekday numbers 0=Sun..6=Sat.
ALTER TABLE shift ADD COLUMN IF NOT EXISTS weekly_off_days integer[];

-- ----------------------------------------------------------------------------
-- 2. shift_assignment (effective-dated employee/group -> shift; resolution
--    precedence lives in the resolver, windows may overlap deterministically)
-- ----------------------------------------------------------------------------
CREATE TABLE shift_assignment (
    id             varchar(255) NOT NULL,
    tenant_id      varchar(255) NOT NULL,
    employee_id    varchar(255),
    source_type    varchar(255) NOT NULL
        CHECK (source_type IN ('EMPLOYEE', 'DEPARTMENT', 'TEAM', 'LOCATION', 'DESIGNATION')),
    source_id      varchar(255) NOT NULL,
    shift_id       varchar(255) NOT NULL,
    effective_from date         NOT NULL,
    effective_to   date,
    created_at     timestamp(6) NOT NULL DEFAULT now(),
    updated_at     timestamp(6) NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT shift_assignment_window_check
        CHECK (effective_to IS NULL OR effective_to >= effective_from),
    CONSTRAINT shift_assignment_source_check
        CHECK (
            (source_type = 'EMPLOYEE' AND employee_id IS NOT NULL AND source_id = employee_id)
            OR (source_type <> 'EMPLOYEE' AND employee_id IS NULL)
        ),
    CONSTRAINT fk_shift_assignment_shift_tenant
        FOREIGN KEY (tenant_id, shift_id) REFERENCES shift (tenant_id, id),
    CONSTRAINT fk_shift_assignment_employee_tenant
        FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id)
);
CREATE UNIQUE INDEX uq_shift_assignment_tenant_id ON shift_assignment (tenant_id, id);
CREATE INDEX idx_shift_assignment_tenant_source
    ON shift_assignment (tenant_id, source_type, source_id, effective_from DESC);
CREATE INDEX idx_shift_assignment_tenant_shift
    ON shift_assignment (tenant_id, shift_id);
CREATE INDEX idx_shift_assignment_tenant_employee
    ON shift_assignment (tenant_id, employee_id) WHERE employee_id IS NOT NULL;

-- ----------------------------------------------------------------------------
-- 3. shift_swap_request (employee asks for a target shift, optionally by
--    swapping with a target employee, on one date; approval materialises
--    single-day EMPLOYEE assignments through the resolver's table)
-- ----------------------------------------------------------------------------
CREATE TABLE shift_swap_request (
    id                   varchar(255) NOT NULL,
    tenant_id            varchar(255) NOT NULL,
    requester_employee_id varchar(255) NOT NULL,
    target_employee_id   varchar(255),
    requested_shift_id   varchar(255),
    swap_date            date         NOT NULL,
    reason               varchar(512),
    status               varchar(255) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    approver_email       varchar(255),
    review_note          varchar(512),
    decided_at           timestamp(6),
    created_at           timestamp(6) NOT NULL DEFAULT now(),
    updated_at           timestamp(6) NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT shift_swap_request_target_check
        CHECK (target_employee_id IS NOT NULL OR requested_shift_id IS NOT NULL),
    CONSTRAINT shift_swap_request_not_self_check
        CHECK (target_employee_id IS NULL OR target_employee_id <> requester_employee_id),
    CONSTRAINT fk_shift_swap_request_requester_tenant
        FOREIGN KEY (tenant_id, requester_employee_id) REFERENCES employee (tenant_id, id),
    CONSTRAINT fk_shift_swap_request_target_employee_tenant
        FOREIGN KEY (tenant_id, target_employee_id) REFERENCES employee (tenant_id, id),
    CONSTRAINT fk_shift_swap_request_shift_tenant
        FOREIGN KEY (tenant_id, requested_shift_id) REFERENCES shift (tenant_id, id)
);
CREATE UNIQUE INDEX uq_shift_swap_request_tenant_id ON shift_swap_request (tenant_id, id);
CREATE INDEX idx_shift_swap_request_tenant_requester_status
    ON shift_swap_request (tenant_id, requester_employee_id, status);
CREATE INDEX idx_shift_swap_request_tenant_target_status
    ON shift_swap_request (tenant_id, target_employee_id, status);

-- ----------------------------------------------------------------------------
-- 4. RLS: ENABLE + FORCE + deny-by-default policy + grants (V2/V7/V12 pattern)
-- ----------------------------------------------------------------------------
ALTER TABLE shift_assignment ENABLE ROW LEVEL SECURITY;
ALTER TABLE shift_assignment FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_shift_assignment ON shift_assignment
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE shift_swap_request ENABLE ROW LEVEL SECURITY;
ALTER TABLE shift_swap_request FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_shift_swap_request ON shift_swap_request
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON shift_assignment TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON shift_swap_request TO workzenhr_app;

GRANT SELECT, INSERT, UPDATE, DELETE ON shift_assignment TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON shift_swap_request TO workzenhr_platform;
