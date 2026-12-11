-- =============================================================================
-- WorkZenHR -- V32: contractor portal sessions + from-employee link (Wave U3)
-- =============================================================================
-- Additive only; V1__baseline.sql stays frozen, V22/V25/V30 contractor
-- conventions reused (lowercase create table, ENABLE+FORCE RLS
-- deny-by-default policy, CRUD grants to workzenhr_app /
-- workzenhr_platform, composite (tenant_id, parent) FKs on the V22
-- (tenant_id, id) unique indexes).
--
-- ----------------------------------------------------------------------------
-- 1. PORTAL SESSIONS (payroll_contractor_session)
-- ----------------------------------------------------------------------------
-- Wave S2/V25 gave contractors a long-lived portal TOKEN (90-day expiry
-- since V30) presented in the X-Contractor-Token header; V32 adds a
-- short-lived SESSION layer on top of it:
--   * POST /api/v1/public/contractors/session exchanges a valid portal
--     token (same hash lookup + expiry rules as the token self-view;
--     legacy NULL-expiry tokens still exchange) for a session whose RAW
--     token is returned exactly once; only its SHA-256 hex digest (64
--     chars, `token_hash`) is stored here.
--   * Sessions live 12 hours (ContractorPortalTokens.SESSION_TTL_HOURS,
--     the single documented source; `expires_at` is stamped at creation
--     and NEVER slides). `revoked_at` is set by logout
--     (POST .../session/logout, idempotent) and by HR minting/rotating
--     the portal token (rotation burns the long-lived token AND revokes
--     outstanding sessions for that contractor — re-exchange then needs
--     the new portal token).
--   * The session-authenticated payslip view
--     (GET /api/v1/public/contractors/payslips/session, header
--     X-Contractor-Session) resolves the session by digest, takes the
--     tenant from the session row (itself derived from the contractor at
--     exchange time) and touches `last_used_at` best-effort. Expired,
--     revoked and unknown sessions all answer the same generic 403.
--   * The partial unique index on `token_hash` (WHERE revoked_at IS
--     NULL) keeps the digest a safe global lookup key while allowing a
--     revoked digest to be superseded; session digests are 32 random
--     bytes so collisions are not a practical concern either way.
--   * Multiple concurrent sessions per contractor are allowed (the
--     unique key is the digest alone, not (tenant, contractor)).
-- The existing portal-token self-view is unchanged: session creation
-- never burns or rotates the portal token.
create table payroll_contractor_session (
    id            varchar(255) NOT NULL,
    tenant_id     varchar(255) NOT NULL,
    contractor_id varchar(255) NOT NULL,
    token_hash    varchar(64)  NOT NULL,
    expires_at    timestamptz  NOT NULL,
    revoked_at    timestamptz,
    created_at    timestamptz  NOT NULL DEFAULT now(),
    last_used_at  timestamptz,
    PRIMARY KEY (id),
    CONSTRAINT fk_payroll_contractor_session_contractor_tenant
        FOREIGN KEY (tenant_id, contractor_id) REFERENCES payroll_contractor (tenant_id, id)
);
CREATE UNIQUE INDEX uq_payroll_contractor_session_tenant_id
    ON payroll_contractor_session (tenant_id, id);
CREATE UNIQUE INDEX uq_payroll_contractor_session_token_hash_live
    ON payroll_contractor_session (token_hash)
    WHERE revoked_at IS NULL;
CREATE INDEX idx_payroll_contractor_session_tenant_contractor
    ON payroll_contractor_session (tenant_id, contractor_id);

-- ----------------------------------------------------------------------------
-- 2. FROM-EMPLOYEE LINK (payroll_contractor.source_employee_id)
-- ----------------------------------------------------------------------------
-- The internal People-sync-lite create path
-- (POST /api/v1/tenant/payroll/contractors/from-employee/{employeeId})
-- copies identity/bank facts from a live employee record via the
-- foundation ContractorSourcePort. `source_employee_id` records that
-- provenance (NULL for contractors created directly): the service
-- refuses a second NON-ENDED contractor for the same source employee
-- (409); once the earlier contractor is ENDED a fresh engagement from
-- the same employee is allowed again.
--   * Composite FK (tenant_id, source_employee_id) -> employee
--     (tenant_id, id), the V22 manager_employee_id precedent (same
--     tenant by construction: the adapter only returns tenant-scoped
--     live employees). NULL source (directly created contractors) is
--     not checked (PostgreSQL MATCH SIMPLE), as with manager FKs.
--   * The partial unique index is the database backstop behind the
--     service-level 409 among live engagements, mirroring the V25/V30
--     partial-index pattern; ENDED rows and NULL sources are excluded
--     so re-engagement after ending stays possible.
ALTER TABLE payroll_contractor
    ADD COLUMN source_employee_id varchar(255);

ALTER TABLE payroll_contractor
    ADD CONSTRAINT fk_payroll_contractor_source_employee_tenant
        FOREIGN KEY (tenant_id, source_employee_id) REFERENCES employee (tenant_id, id);

CREATE INDEX idx_payroll_contractor_tenant_source_employee
    ON payroll_contractor (tenant_id, source_employee_id);
CREATE UNIQUE INDEX uq_payroll_contractor_tenant_source_employee_live
    ON payroll_contractor (tenant_id, source_employee_id)
    WHERE source_employee_id IS NOT NULL AND status <> 'ENDED';

-- ----------------------------------------------------------------------------
-- 3. RLS: ENABLE + FORCE + deny-by-default policy + grants (V22 pattern)
-- ----------------------------------------------------------------------------
-- payroll_contractor already carries its V22 policy/grants; the new
-- source_employee_id column inherits them unchanged.
ALTER TABLE payroll_contractor_session ENABLE ROW LEVEL SECURITY;
ALTER TABLE payroll_contractor_session FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_payroll_contractor_session ON payroll_contractor_session
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_contractor_session TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_contractor_session TO workzenhr_platform;

-- Deploy contract: Hibernate `validate` runs together with the updated
-- PayrollContractor (source_employee_id varchar(255)) and the new
-- PayrollContractorSession entity (timestamptz -> OffsetDateTime;
-- token_hash varchar(64) mirrors the DDL exactly; the conditional
-- uniques are partial indexes, not JPA-expressible).
