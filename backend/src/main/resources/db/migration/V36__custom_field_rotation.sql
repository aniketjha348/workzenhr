-- =============================================================================
-- WorkZenHR -- V36: async custom-field encryption-key rotation job (round 3)
-- =============================================================================
-- Additive only; V24__custom_fields.sql / V33__custom_field_sections.sql stay
-- frozen. Conventions reused from V24/V26: lowercase create table, ENABLE +
-- FORCE RLS deny-by-default policy, CRUD grants to workzenhr_app /
-- workzenhr_platform.
--
-- What this adds:
--   custom_field_rotation_job -- one durable row per async rotation request
--   (POST .../custom-fields/defs/re-encrypt-async). The DB row IS the
--   durability (transactional-outbox pattern, same decision as V12 webhook
--   outbox / V26 workflow queue): the "custom-fields-rotate" WorkerJobPort
--   handler (prompt queue drain and/or daily ops) claims the oldest PENDING
--   job per tenant, flips it RUNNING, re-encrypts every enc:v1: value of the
--   tenant in ONE transaction (decrypt-all-first in memory, then write --
--   the same semantics as the synchronous re-encrypt endpoint), and marks
--   the row DONE (counts recorded) or FAILED (error_summary recorded, zero
--   value writes on the failure paths that abort before the write phase).
--   Rows are never deleted here; DONE/FAILED rows are the ops audit trail
--   (retention is a follow-up, same as workflow_event_queue).
--
-- Keys are NEVER stored on this table. At most the SHA-256 fingerprints
-- (lowercase hex, 64 chars) of the supplied old/new keys are recorded for
-- audit: fingerprints supplied (or derivable) at enqueue time let the worker
-- verify at drain time that the keys it reads from its environment
-- (workzenhr.custom-fields.rotation-old-key / rotation-new-key) are the keys
-- the requester intended, without the keys themselves ever touching the DB,
-- logs, or the queue payload.
--
-- Count semantics (mirroring the synchronous result DTO):
--   total_count    -- custom_field_value rows scanned for the tenant
--   rotated_count  -- enc:v1: values re-encrypted under the new key
--   failed_count   -- enc:v1: values that did not decrypt under the old key
--                     (corrupt/tampered rows), left untouched
--   plain_skipped  -- text values without the enc:v1: prefix, never encrypted
--                     by rotation
-- On a FAILED job caused by absent/invalid/mismatched environment keys,
-- rotated_count is 0 and no value row was written.
--
-- Deploy contract: Hibernate `validate` runs together with the updated
-- CustomFieldRotationJob entity.
-- =============================================================================

create table custom_field_rotation_job (
    id                      varchar(255) NOT NULL,
    tenant_id               varchar(255) NOT NULL,
    status                  varchar(16)  NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'RUNNING', 'DONE', 'FAILED')),
    total_count             integer      NOT NULL DEFAULT 0,
    rotated_count           integer      NOT NULL DEFAULT 0,
    failed_count            integer      NOT NULL DEFAULT 0,
    plain_skipped           integer      NOT NULL DEFAULT 0,
    old_key_fingerprint     varchar(64),
    new_key_fingerprint     varchar(64),
    error_summary           text,
    created_by              varchar(255),
    created_at              timestamptz  NOT NULL DEFAULT now(),
    started_at              timestamptz,
    finished_at             timestamptz,
    PRIMARY KEY (id),
    CONSTRAINT ck_custom_field_rotation_job_counts_non_negative
        CHECK (total_count >= 0 AND rotated_count >= 0
            AND failed_count >= 0 AND plain_skipped >= 0),
    CONSTRAINT ck_custom_field_rotation_job_old_key_fingerprint
        CHECK (old_key_fingerprint IS NULL OR old_key_fingerprint ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_custom_field_rotation_job_new_key_fingerprint
        CHECK (new_key_fingerprint IS NULL OR new_key_fingerprint ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_custom_field_rotation_job_finished_after_started
        CHECK (finished_at IS NULL OR started_at IS NULL OR finished_at >= started_at)
);
create unique index uq_custom_field_rotation_job_tenant_id
    on custom_field_rotation_job (tenant_id, id);
create index idx_custom_field_rotation_job_tenant_status_created
    on custom_field_rotation_job (tenant_id, status, created_at);

-- ----------------------------------------------------------------------------
-- RLS: ENABLE + FORCE + deny-by-default policy + grants (V24/V26 pattern)
-- ----------------------------------------------------------------------------
ALTER TABLE custom_field_rotation_job ENABLE ROW LEVEL SECURITY;
ALTER TABLE custom_field_rotation_job FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_custom_field_rotation_job ON custom_field_rotation_job
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON custom_field_rotation_job TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON custom_field_rotation_job TO workzenhr_platform;
