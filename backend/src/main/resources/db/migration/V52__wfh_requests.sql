-- =============================================================================
-- WorkZenHR -- V52: Work From Home requests (attendance-owned, issue #64)
-- =============================================================================
-- Additive only; V1__baseline.sql stays frozen, V2/V7/V13 RLS conventions reused.
--   1. wfh_policy: one optional policy row per tenant (lazy defaults live in
--      the service when a tenant has not saved one yet): enabled flag, maximum
--      days per request and per calendar month, minimum notice days, whether
--      half-day requests are allowed and whether a reason is required.
--   2. wfh_request: tenant + employee scoped WFH request over an inclusive
--      date range with an optional single-day half-day flag, a reason, and a
--      PENDING -> APPROVED | REJECTED | CANCELLED lifecycle. Approval chains
--      materialise in the approvals-owned approval_step table with
--      entity_type = 'WFH_REQUEST' (V6 table, unchanged).
-- Both tables: tenant_id + ENABLE/FORCE RLS deny-by-default policies + CRUD
-- grants to workzenhr_app / workzenhr_platform.
--
-- Honest limits (documented, not faked):
--   * Overlap with another PENDING/APPROVED WFH request is validated by the
--     service through a repository query; the DB carries only the shape CHECKs
--     plus the composite employee FK (mirroring shift_swap_request in V13).
--   * "days" is the count of working days in the range (weekly off days and
--     holidays excluded) computed by the service; half-day requests store 0.50
--     or 0.25? No -- a single half-day stores 0.50 and must have start = end
--     (CHECK below).
-- =============================================================================

CREATE TABLE wfh_policy (
    id                    varchar(255) NOT NULL,
    tenant_id             varchar(255) NOT NULL,
    enabled               boolean      NOT NULL DEFAULT true,
    max_days_per_request  integer      NOT NULL DEFAULT 5,
    max_days_per_month    integer      NOT NULL DEFAULT 10,
    min_notice_days       integer      NOT NULL DEFAULT 0,
    allow_half_day        boolean      NOT NULL DEFAULT true,
    require_reason        boolean      NOT NULL DEFAULT true,
    created_at            timestamp(6) NOT NULL DEFAULT now(),
    updated_at            timestamp(6) NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT wfh_policy_max_per_request_check CHECK (max_days_per_request BETWEEN 1 AND 90),
    CONSTRAINT wfh_policy_max_per_month_check CHECK (max_days_per_month BETWEEN 1 AND 31),
    CONSTRAINT wfh_policy_min_notice_check CHECK (min_notice_days BETWEEN 0 AND 60)
);
CREATE UNIQUE INDEX uq_wfh_policy_tenant_id ON wfh_policy (tenant_id, id);

CREATE TABLE wfh_request (
    id             varchar(255) NOT NULL,
    tenant_id      varchar(255) NOT NULL,
    employee_id    varchar(255) NOT NULL,
    start_date     date         NOT NULL,
    end_date       date         NOT NULL,
    days           numeric(5,2) NOT NULL,
    half_day       boolean      NOT NULL DEFAULT false,
    reason         varchar(500),
    status         varchar(255) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
    approver_email varchar(255),
    review_note    varchar(512),
    decided_at     timestamp(6),
    created_at     timestamp(6) NOT NULL DEFAULT now(),
    updated_at     timestamp(6) NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT wfh_request_range_check CHECK (end_date >= start_date),
    CONSTRAINT wfh_request_half_day_check CHECK (NOT half_day OR start_date = end_date),
    CONSTRAINT wfh_request_days_check CHECK (days > 0),
    CONSTRAINT fk_wfh_request_employee_tenant
        FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id)
);
CREATE UNIQUE INDEX uq_wfh_request_tenant_id ON wfh_request (tenant_id, id);
CREATE INDEX idx_wfh_request_tenant_employee_status
    ON wfh_request (tenant_id, employee_id, status);
CREATE INDEX idx_wfh_request_tenant_dates
    ON wfh_request (tenant_id, start_date, end_date);

ALTER TABLE wfh_policy ENABLE ROW LEVEL SECURITY;
ALTER TABLE wfh_policy FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_wfh_policy ON wfh_policy
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE wfh_request ENABLE ROW LEVEL SECURITY;
ALTER TABLE wfh_request FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_wfh_request ON wfh_request
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON wfh_policy TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON wfh_request TO workzenhr_app;

GRANT SELECT, INSERT, UPDATE, DELETE ON wfh_policy TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON wfh_request TO workzenhr_platform;
