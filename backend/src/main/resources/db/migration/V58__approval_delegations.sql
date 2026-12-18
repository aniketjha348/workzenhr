-- =============================================================================
-- WorkZenHR -- V58: approval delegation (out-of-office handover, issue #111)
-- =============================================================================
-- Additive only; V1__baseline.sql stays frozen, V2/V7/V13 RLS conventions reused.
--
-- A delegation hands a manager's approval decisions to another tenant user for
-- a bounded window. Rows are owned by the delegator (created/revoked by them)
-- and read by both parties:
--   * delegate_user_id  -- who acts while the delegator is away
--   * module            -- optional narrow scope (LEAVE, EXPENSE, ...); null =
--                          every module
--   * starts_at/ends_at -- the active window; the service checks "now" inside
--                          it, the table only enforces ends_at > starts_at
--   * revoked_at        -- soft revoke; a revoked row is never active again
--
-- The approval_step row keeps its original approver; the chain engine checks
-- an active delegation when authorising a decision, so the audit trail still
-- names the person the step was assigned to. Honest limit (documented in
-- docs/modules/approvals.md): each owning module's own approver gate still
-- runs before the chain, so a delegate also needs that module's permission.
-- =============================================================================

CREATE TABLE approval_delegation (
    id                varchar(255) NOT NULL,
    tenant_id         varchar(255) NOT NULL,
    delegator_user_id varchar(255) NOT NULL,
    delegator_email   varchar(255),
    delegate_user_id  varchar(255) NOT NULL,
    delegate_email    varchar(255),
    module            varchar(255),
    note              varchar(500),
    starts_at         timestamp(6) NOT NULL,
    ends_at           timestamp(6) NOT NULL,
    revoked_at        timestamp(6),
    created_at        timestamp(6) NOT NULL DEFAULT now(),
    updated_at        timestamp(6) NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT approval_delegation_range_check CHECK (ends_at > starts_at),
    CONSTRAINT approval_delegation_not_self_check CHECK (delegator_user_id <> delegate_user_id)
);
CREATE UNIQUE INDEX uq_approval_delegation_tenant_id ON approval_delegation (tenant_id, id);
CREATE INDEX idx_approval_delegation_tenant_delegate
    ON approval_delegation (tenant_id, delegate_user_id);
CREATE INDEX idx_approval_delegation_tenant_delegator
    ON approval_delegation (tenant_id, delegator_user_id);

ALTER TABLE approval_delegation ENABLE ROW LEVEL SECURITY;
ALTER TABLE approval_delegation FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_approval_delegation ON approval_delegation
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON approval_delegation TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON approval_delegation TO workzenhr_platform;
