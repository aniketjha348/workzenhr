-- =============================================================================
-- WorkZenHR -- V48: trigram GIN indexes for contains-search (global search,
-- directory and audit-log search)
-- =============================================================================
-- Additive only: no table/column/RLS/grant changes (so the tables-only RLS
-- guard in SchemaBaselineTest is unaffected). Plain CREATE INDEX without
-- IF NOT EXISTS follows the prevailing migration style (V38): Flyway tracks
-- applied versions and a duplicate name fails loudly.
--
-- Why: these read paths all filter with a leading-wildcard LIKE
-- (`lower(col) like '%term%'`), which a B-tree index cannot serve — every
-- search seq-scans the tenant's rows. A GIN trigram index (pg_trgm) serves
-- leading-wildcard LIKE/ILIKE on the indexed expression. `pg_trgm` ships as
-- a trusted extension on PostgreSQL 13+ (Neon / RDS), so CREATE EXTENSION
-- works for the database owner without superuser.
--
-- Covered queries (verified against V1-V47 column names):
--   * reports GlobalSearchServiceImpl: employee full name / code / email,
--     announcements.title, document_file.name, job_opening.title
--   * employees EmployeeRepository directory search: first/last name, code,
--     email
--   * recruitment CandidateRepository search: candidate.name/email/phone
--   * platformadmin TenantRepository / audit log search: tenant name/slug,
--     platform_audit_log summary/action
--   * settings TenantAuditLogRepository search: tenant_audit_log summary/action
--   * employees DepartmentRepository search: department.name
-- =============================================================================

CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- Employee global search (concatenated full name) + directory column searches.
CREATE INDEX idx_employee_full_name_trgm
    ON employee USING gin ((lower(first_name || ' ' || last_name)) gin_trgm_ops);
CREATE INDEX idx_employee_first_name_trgm
    ON employee USING gin (lower(first_name) gin_trgm_ops);
CREATE INDEX idx_employee_last_name_trgm
    ON employee USING gin (lower(last_name) gin_trgm_ops);
CREATE INDEX idx_employee_code_trgm
    ON employee USING gin (lower(employee_code) gin_trgm_ops);
CREATE INDEX idx_employee_email_trgm
    ON employee USING gin (lower(email) gin_trgm_ops);

-- Global search entity titles / names.
CREATE INDEX idx_announcement_title_trgm
    ON announcements USING gin (lower(title) gin_trgm_ops);
CREATE INDEX idx_document_file_name_trgm
    ON document_file USING gin (lower(name) gin_trgm_ops);
CREATE INDEX idx_job_opening_title_trgm
    ON job_opening USING gin (lower(title) gin_trgm_ops);

-- Directory / recruitment searches.
CREATE INDEX idx_department_name_trgm
    ON department USING gin (lower(name) gin_trgm_ops);
CREATE INDEX idx_candidate_name_trgm
    ON candidate USING gin (name gin_trgm_ops);
CREATE INDEX idx_candidate_email_trgm
    ON candidate USING gin (email gin_trgm_ops);

-- Platform directory + audit-log searches.
CREATE INDEX idx_tenant_name_trgm
    ON tenant USING gin (lower(name) gin_trgm_ops);
CREATE INDEX idx_tenant_slug_trgm
    ON tenant USING gin (lower(slug) gin_trgm_ops);
CREATE INDEX idx_platform_audit_summary_trgm
    ON platform_audit_log USING gin (lower(summary) gin_trgm_ops);
CREATE INDEX idx_platform_audit_action_trgm
    ON platform_audit_log USING gin (lower(action) gin_trgm_ops);
CREATE INDEX idx_tenant_audit_summary_trgm
    ON tenant_audit_log USING gin (lower(summary) gin_trgm_ops);
CREATE INDEX idx_tenant_audit_action_trgm
    ON tenant_audit_log USING gin (lower(action) gin_trgm_ops);
