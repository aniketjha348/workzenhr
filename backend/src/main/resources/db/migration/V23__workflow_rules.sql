-- =============================================================================
-- WorkZenHR -- V23: Workflow rules + executions (Wave R5, notifications-owned)
-- =============================================================================
-- Additive only; V1__baseline.sql stays frozen, V2/V12/V13 RLS + composite-FK
-- conventions reused. 2 tenant tables (ENABLE + FORCE RLS deny-by-default
-- policy + CRUD grants to workzenhr_app / workzenhr_platform + composite
-- (tenant_id, rule_id) FK).
--
-- What this adds (honest scope): a synchronous, in-transaction trigger-rule
-- foundation layered ON TOP of the domain events business modules already
-- emit (leave.decided, payroll.run.paid, employee.created, ...). It does NOT
-- touch the approvals module: approval chains (ApprovalChainService) are the
-- multi-step decision workflow and keep working exactly as before; workflow
-- rules here are a separate notification/webhook side-effect layer evaluated
-- when a producer fires a WorkflowTriggerPort event.
--
--   workflow_rule
--       One tenant-configured rule: when `event_type` fires and
--       `conditions_json` matches the flat payload, run `actions_json`.
--       conditions_json is nullable TEXT (null/blank = match-all). Accepted
--       shapes (see WorkflowJsonSupport): an array of predicates
--       [{"field":..,"op":"equals|notEquals|in","value"|"values":..}] (AND),
--       a single predicate object, or a flat shorthand object
--       {"field": scalar | {"op":..,"value"|"values":..}}. Only flat payload
--       fields are compared; a missing field never matches. Malformed
--       conditions are rejected at admin-CRUD time, and at evaluation time a
--       malformed stored rule is skipped (never fails the producer).
--       actions_json is a TEXT JSON array of
--       {"type":"EMAIL|WEBHOOK|NOTIFY", ...params} objects; params are
--       free-form per type (recipient, subject, templates with $${field}
--       substitution against the flat payload, webhook event override,
--       notify target/title/body/kind/link).
--       Soft delete: deleted_at set + is_enabled cleared; rows are never
--       hard-deleted here so workflow_execution FKs stay intact.
--
--   workflow_execution
--       One row per rule that MATCHED (actions attempted) plus one row per
--       MALFORMED rule skipped at evaluation time. Valid non-matching rules
--       write NO row (noise control; they are indistinguishable from having
--       no rule). status:
--         EVALUATED         matched, but zero actions configured
--         SKIPPED_NO_MATCH  malformed conditions_json/actions_json rule
--                           skipped at evaluation (detail_json says why);
--                           NOT written for ordinary non-matches
--         ACTIONS_DONE      matched and every action succeeded
--         PARTIAL_FAILURE   matched and at least one action failed
--                           (including all-failed; per-action detail in
--                           detail_json; other actions still ran)
--       detail_json is engine-built TEXT: {reason, malformed?...,
--       actions:[{type,status,detail}]}. It never contains payload values
--       beyond action type/result names (no recipients, no secrets).
--       payload_json stores the fired payload verbatim for admin debugging
--       (the executions admin route is settings:manage-gated, tenant-scoped).
--
-- Deferred honestly (later slices, not faked here): async worker scheduling
-- (evaluation is synchronous in the producer transaction; a JPA flush
-- failure can still mark that transaction rollback-only -- see
-- WorkflowTriggerPort javadoc), field-update/record-mutation actions,
-- rule versioning/history, retries for failed actions, and producer call
-- sites in leave/payroll/employees (integrator wiring via the
-- WorkflowTriggerPort foundation port).
--
-- Prerequisites: run as table owner (or superuser). Deploy contract:
-- Hibernate `validate` requires this migration applied together with the
-- WorkflowRule / WorkflowExecution entities. Entity @Column shapes mirror
-- this DDL exactly (varchar widths, TEXT, timestamptz).
-- =============================================================================

-- ----------------------------------------------------------------------------
-- 1. workflow_rule (tenant-configured trigger rules; soft-deletable)
-- ----------------------------------------------------------------------------
create table workflow_rule (
    id              varchar(255) NOT NULL,
    tenant_id       varchar(255) NOT NULL,
    name            varchar(255) NOT NULL,
    event_type      varchar(128) NOT NULL,
    conditions_json text,
    actions_json    text         NOT NULL,
    is_enabled      boolean      NOT NULL DEFAULT true,
    deleted_at      timestamptz,
    created_by      varchar(255) NOT NULL,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (id)
);
create unique index uq_workflow_rule_tenant_id on workflow_rule (tenant_id, id);
create index idx_workflow_rule_tenant_event_enabled
    on workflow_rule (tenant_id, event_type, is_enabled);

-- ----------------------------------------------------------------------------
-- 2. workflow_execution (engine audit: matched rules + malformed skips only)
-- ----------------------------------------------------------------------------
create table workflow_execution (
    id           varchar(255) NOT NULL,
    tenant_id    varchar(255) NOT NULL,
    rule_id      varchar(255) NOT NULL,
    event_type   varchar(128) NOT NULL,
    payload_json text         NOT NULL,
    status       varchar(32)  NOT NULL
        CHECK (status IN ('EVALUATED', 'SKIPPED_NO_MATCH', 'ACTIONS_DONE', 'PARTIAL_FAILURE')),
    detail_json  text,
    created_at   timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT fk_workflow_execution_rule_tenant
        FOREIGN KEY (tenant_id, rule_id) REFERENCES workflow_rule (tenant_id, id)
);
create unique index uq_workflow_execution_tenant_id on workflow_execution (tenant_id, id);
create index idx_workflow_execution_tenant_created
    on workflow_execution (tenant_id, created_at DESC);
create index idx_workflow_execution_tenant_rule_created
    on workflow_execution (tenant_id, rule_id, created_at DESC);

-- ----------------------------------------------------------------------------
-- 3. RLS: ENABLE + FORCE + deny-by-default policy + grants (V2/V12/V13 pattern)
-- ----------------------------------------------------------------------------
ALTER TABLE workflow_rule ENABLE ROW LEVEL SECURITY;
ALTER TABLE workflow_rule FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_workflow_rule ON workflow_rule
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE workflow_execution ENABLE ROW LEVEL SECURITY;
ALTER TABLE workflow_execution FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_workflow_execution ON workflow_execution
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON workflow_rule TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON workflow_execution TO workzenhr_app;

GRANT SELECT, INSERT, UPDATE, DELETE ON workflow_rule TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON workflow_execution TO workzenhr_platform;
