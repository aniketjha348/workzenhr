-- =============================================================================
-- WorkZenHR -- V59: Employee profile change requests (issue #108)
-- =============================================================================
-- Additive only; V1__baseline.sql stays frozen, V2/V15 RLS conventions reused.
--   1. employee_profile_change_request: an ESS-raised request to correct
--      self-maintained profile fields (phone, address, emergency contact,
--      date of birth, gender). Changes are stored as a JSON object of
--      field -> proposed value so HR sees exactly what was asked.
--      PENDING -> APPROVED | REJECTED | CANCELLED lifecycle. When the tenant
--      has an EMPLOYEE_PROFILE approval workflow the chain materialises in
--      the approvals-owned approval_step table with
--      entity_type = 'EMPLOYEE_PROFILE_CHANGE_REQUEST'; HR still makes the
--      final decision from the employee record (the employees service owns
--      the write-back).
--   2. RLS: tenant_id + ENABLE/FORCE deny-by-default policy + CRUD grants to
--      workzenhr_app / workzenhr_platform (V2/V15 pattern).
-- =============================================================================

CREATE TABLE employee_profile_change_request (
    id                   varchar(255) NOT NULL,
    tenant_id            varchar(255) NOT NULL,
    employee_id          varchar(255) NOT NULL,
    requested_by_user_id varchar(255),
    requested_by_email   varchar(255),
    changes_json         TEXT         NOT NULL,
    note                 varchar(1000),
    status               varchar(32)  NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
    decided_by_email     varchar(255),
    decision_note        varchar(1000),
    decided_at           timestamp(6),
    created_at           timestamp(6) NOT NULL DEFAULT now(),
    updated_at           timestamp(6) NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT fk_employee_profile_change_request_employee_tenant
        FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id)
);
CREATE UNIQUE INDEX uq_employee_profile_change_request_tenant_id
    ON employee_profile_change_request (tenant_id, id);
CREATE INDEX idx_employee_profile_change_request_tenant_employee_created
    ON employee_profile_change_request (tenant_id, employee_id, created_at DESC);
CREATE INDEX idx_employee_profile_change_request_tenant_status
    ON employee_profile_change_request (tenant_id, status);

ALTER TABLE employee_profile_change_request ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_profile_change_request FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_employee_profile_change_request ON employee_profile_change_request
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON employee_profile_change_request TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON employee_profile_change_request TO workzenhr_platform;
