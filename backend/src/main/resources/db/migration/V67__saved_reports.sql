-- =============================================================================
-- WorkZenHR -- V67: saved reports (report library / builder, issue #114)
-- =============================================================================
-- Numbering note: V61-V63 belong to recruitment (#112), V64 to leave (#110),
-- V65 to performance (#113) and V66 is reserved by #116, so this migration is
-- V67. Additive only; V1__baseline.sql stays frozen, V2/V15 RLS conventions reused.
--
-- A saved report stores a named, re-runnable custom-report definition:
--   * definition_json  -- the validated builder definition (entity, columns,
--                         filters, group-by/aggregate, limit) as JSON text.
--                         The backend re-validates it against the field
--                         allowlist on every run, so a stale saved definition
--                         can never widen what a field is allowed to read.
--   * shared_roles     -- comma-separated tenant role codes the report is
--                         shared with; NULL/empty = private to the creator.
--   * pinned           -- shows the report in the pinned strip (the
--                         "scheduled delivery" stand-in until a scheduler
--                         exists; the UI also offers a copyable link).
--   * created_by_*     -- ownership; only the creator (or an owner) may edit,
--                         delete or re-share.
-- Scheduled delivery is deliberately NOT modelled here: no scheduler exists
-- yet (documented in docs/modules/reports.md), so there is nothing honest to
-- persist. Adding it later is a purely additive migration.
-- =============================================================================

CREATE TABLE saved_report (
    id                 varchar(255) NOT NULL,
    tenant_id          varchar(255) NOT NULL,
    name               varchar(160) NOT NULL,
    description        varchar(500),
    definition_json    TEXT         NOT NULL,
    shared_roles       varchar(500),
    pinned             boolean      NOT NULL DEFAULT false,
    created_by_user_id varchar(255),
    created_by_email   varchar(255),
    created_at         timestamp(6) NOT NULL DEFAULT now(),
    updated_at         timestamp(6) NOT NULL DEFAULT now(),
    PRIMARY KEY (id)
);
CREATE UNIQUE INDEX uq_saved_report_tenant_id ON saved_report (tenant_id, id);
CREATE UNIQUE INDEX uq_saved_report_tenant_name ON saved_report (tenant_id, lower(name));
CREATE INDEX idx_saved_report_tenant_creator ON saved_report (tenant_id, created_by_user_id);
CREATE INDEX idx_saved_report_tenant_pinned ON saved_report (tenant_id, pinned);

ALTER TABLE saved_report ENABLE ROW LEVEL SECURITY;
ALTER TABLE saved_report FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_saved_report ON saved_report
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON saved_report TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON saved_report TO workzenhr_platform;
