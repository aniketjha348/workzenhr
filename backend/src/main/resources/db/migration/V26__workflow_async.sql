-- =============================================================================
-- WorkZenHR -- V26: Workflow async evaluation + rule versioning (Wave S3)
-- =============================================================================
-- Additive only; V1__baseline.sql and V2..V24 stay frozen (V25 is owned by a
-- parallel slice and must land before this file runs). Conventions reused
-- from V23/V12/V24: lowercase create table, composite tenant indexes,
-- ENABLE + FORCE RLS deny-by-default policy, CRUD grants to
-- workzenhr_app / workzenhr_platform.
--
-- What this adds (honest scope):
--   1. workflow_event_queue -- the durable async-evaluation queue behind
--      WorkflowTriggerPort.fire() (see V23 for the synchronous R5 semantics
--      this replaces). Producers now only INSERT one row in their own
--      transaction (transactional-outbox pattern, same durability contract
--      as webhook enqueue in V12) and return immediately; evaluation runs
--      later in the notifications "workflow-evaluate" WorkerJobPort
--      handler, which claims PENDING rows oldest-first per tenant, marks
--      PROCESSING, runs the unchanged synchronous engine, then DONE -- or,
--      on an engine exception, back to PENDING with attempts++ until the
--      attempt cap (5, enforced in the drain service) makes it terminally
--      FAILED with last_error recorded. processed_at is the last attempt
--      completion time (null until first drain). Rows are never deleted
--      here; DONE/FAILED rows are the ops audit trail (retention is a
--      follow-up, same as workflow_execution).
--   2. workflow_rule.version_no -- optimistic-concurrency-free revision
--      counter, DEFAULT 1 for existing rows; the admin service increments
--      it on substantive patches only (eventType / conditions / actions /
--      effective enabled changes; name-only edits do not bump).
--   3. workflow_execution.rule_version_no -- snapshot of the rule's
--      version_no at evaluation time (nullable: executions written before
--      V26 have no snapshot). The engine stamps the rule's current version
--      on every row it writes from now on.
--
-- Semantics change callers must know (also on WorkflowTriggerPort javadoc):
-- rule side effects (EMAIL / WEBHOOK / NOTIFY / FIELD_UPDATE) no longer run
-- inside the producer transaction and no longer roll it back on rule
-- problems; they commit-or-fail with the queue row's worker transaction.
-- A producer rollback still discards its queue row (outbox atomicity).
-- =============================================================================

-- ----------------------------------------------------------------------------
-- 1. Rule + execution versioning (V26 alters of the V23 tables)
-- ----------------------------------------------------------------------------
ALTER TABLE workflow_rule
    ADD COLUMN version_no integer NOT NULL DEFAULT 1;

ALTER TABLE workflow_execution
    ADD COLUMN rule_version_no integer;

COMMENT ON COLUMN workflow_rule.version_no
    IS 'Rule revision: 1 at create, +1 per substantive admin patch (event/conditions/actions/effective-enabled).';
COMMENT ON COLUMN workflow_execution.rule_version_no
    IS 'workflow_rule.version_no snapshot at evaluation time; NULL for executions written before V26.';

-- ----------------------------------------------------------------------------
-- 2. workflow_event_queue (async evaluation outbox; one row per fire())
-- ----------------------------------------------------------------------------
create table workflow_event_queue (
    id            varchar(255) NOT NULL,
    tenant_id     varchar(255) NOT NULL,
    event_type    varchar(128) NOT NULL,
    payload_json  text         NOT NULL,
    status        varchar(16)  NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'PROCESSING', 'DONE', 'FAILED')),
    attempts      integer      NOT NULL DEFAULT 0,
    last_error    text,
    created_at    timestamptz  NOT NULL DEFAULT now(),
    processed_at  timestamptz,
    PRIMARY KEY (id),
    CONSTRAINT ck_workflow_event_queue_attempts_non_negative
        CHECK (attempts >= 0)
);
create unique index uq_workflow_event_queue_tenant_id on workflow_event_queue (tenant_id, id);
create index idx_workflow_event_queue_tenant_status_created
    on workflow_event_queue (tenant_id, status, created_at);

-- ----------------------------------------------------------------------------
-- 3. RLS: ENABLE + FORCE + deny-by-default policy + grants (V23 pattern)
-- ----------------------------------------------------------------------------
ALTER TABLE workflow_event_queue ENABLE ROW LEVEL SECURITY;
ALTER TABLE workflow_event_queue FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_workflow_event_queue ON workflow_event_queue
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON workflow_event_queue TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON workflow_event_queue TO workzenhr_platform;
