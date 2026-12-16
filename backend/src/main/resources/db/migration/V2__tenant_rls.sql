-- =============================================================================
-- WorkZenHR — V2: database-level tenant isolation (RLS) + role split
-- =============================================================================
-- Wave U (2026-12-09, master prompt §5.1/§5.2, DATABASE_DESIGN §5/§6).
-- V1__baseline.sql is frozen; everything here is additive.
--
-- What this migration does:
--   1. Creates two NOLOGIN roles: workzenhr_app (tenant scope, RLS-bound)
--      and workzenhr_platform (BYPASSRLS, operator scope). The Flyway/migrator
--      user is granted membership so the app can SET LOCAL ROLE per transaction
--      (see TenantScopedTransactionManager); in production run Flyway as a
--      dedicated migrator (superuser or CREATEROLE + table owner).
--   2. ENABLE + FORCE row-level security on every tenant-scoped table (61)
--      with a deny-by-default policy keyed on the transaction-local GUC
--      app.tenant_id. Unset/empty GUC matches no row (fail closed).
--   3. RLS (not forced) on platform/global tables so the grants + scope policy
--      document who may touch them; the platform role bypasses via BYPASSRLS.
--   4. Least-privilege grants: app role gets CRUD on tenant tables and
--      SELECT on tenant/plans (+INSERT/SELECT demo_request); platform role
--      gets CRUD everywhere. TRUNCATE/DDL are never granted.
--   5. Composite (tenant_id, <parent_id>) foreign keys for the 35
--      relationships whose column types line up exactly, so a cross-tenant
--      reference is rejected by the database itself (SQLSTATE 23503).
--      The remaining 24 candidate relationships are deliberately NOT
--      constrained here: their varchar lengths differ between child and
--      parent mappings (e.g. tenant_id varchar(255) vs varchar(64),
--      id varchar(255) vs varchar(64)); they need entity @Column length
--      normalisation first (tracked in docs/TASKS.md). RLS still isolates
--      those rows; only the FK backstop is deferred.
--      The 3 single-column leave FKs from V1 are dropped as superseded.
--   6. Append-only triggers on the ledger/audit tables whose writers are
--      verified insert-only: leave_ledger_entry, tenant_audit_log,
--      platform_audit_log, document_access_log. employee_event is the
--      next candidate once its writer paths are re-verified.
--
-- Transaction binding (application side): at transaction start the app
-- runs SET LOCAL ROLE + set_config('app.tenant_id', <server-derived tenant>,
-- true). The tenant value always comes from the authenticated session or
-- the host-resolved TenantContextHolder — never from client input.
--
-- Prerequisites: run as a role that owns the tables (or superuser) with
-- CREATEROLE. Verified against PostgreSQL 16 by
-- RlsTenantIsolationIntegrationTest (opt-in, disposable database).

-- -----------------------------------------------------------------------------
-- 1. Roles
-- -----------------------------------------------------------------------------
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'workzenhr_app') THEN
        CREATE ROLE workzenhr_app NOLOGIN;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'workzenhr_platform') THEN
        CREATE ROLE workzenhr_platform NOLOGIN;
    END IF;
END $$;

-- Hardening only: the attributes below are PostgreSQL defaults for a role
-- created above, and managed PostgreSQL (e.g. Neon) does not allow a
-- non-superuser to specify SUPERUSER/BYPASSRLS options at all. The platform
-- scope does not depend on BYPASSRLS: platform tables' RLS policies are keyed
-- on app.scope = 'platform' (set by TenantScopedTransactionManager).
DO $$
BEGIN
    ALTER ROLE workzenhr_app NOLOGIN NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE NOREPLICATION;
    ALTER ROLE workzenhr_platform NOLOGIN NOSUPERUSER BYPASSRLS NOCREATEDB NOCREATEROLE NOREPLICATION;
EXCEPTION WHEN insufficient_privilege THEN
    RAISE NOTICE 'Skipping role attribute hardening: current role cannot alter role attributes (managed PostgreSQL)';
END $$;

-- The migrator must be a member so the app (connecting as the migrator)
-- can SET LOCAL ROLE into either scope inside a transaction.
DO $$
BEGIN
    EXECUTE format('GRANT workzenhr_app TO %I', CURRENT_USER);
    EXECUTE format('GRANT workzenhr_platform TO %I', CURRENT_USER);
END $$;

-- -----------------------------------------------------------------------------
-- 2. Tenant tables: ENABLE + FORCE RLS, deny-by-default policies
-- -----------------------------------------------------------------------------
ALTER TABLE announcement_acks ENABLE ROW LEVEL SECURITY;
ALTER TABLE announcement_acks FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_announcement_acks ON announcement_acks
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE announcements ENABLE ROW LEVEL SECURITY;
ALTER TABLE announcements FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_announcements ON announcements
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE approval_step ENABLE ROW LEVEL SECURITY;
ALTER TABLE approval_step FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_approval_step ON approval_step
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE approval_workflow ENABLE ROW LEVEL SECURITY;
ALTER TABLE approval_workflow FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_approval_workflow ON approval_workflow
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE asset ENABLE ROW LEVEL SECURITY;
ALTER TABLE asset FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_asset ON asset
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE asset_assignment ENABLE ROW LEVEL SECURITY;
ALTER TABLE asset_assignment FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_asset_assignment ON asset_assignment
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE attendance_correction ENABLE ROW LEVEL SECURITY;
ALTER TABLE attendance_correction FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_attendance_correction ON attendance_correction
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE attendance_record ENABLE ROW LEVEL SECURITY;
ALTER TABLE attendance_record FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_attendance_record ON attendance_record
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE candidate ENABLE ROW LEVEL SECURITY;
ALTER TABLE candidate FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_candidate ON candidate
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE department ENABLE ROW LEVEL SECURITY;
ALTER TABLE department FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_department ON department
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE designation ENABLE ROW LEVEL SECURITY;
ALTER TABLE designation FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_designation ON designation
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE document_access_log ENABLE ROW LEVEL SECURITY;
ALTER TABLE document_access_log FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_document_access_log ON document_access_log
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE document_file ENABLE ROW LEVEL SECURITY;
ALTER TABLE document_file FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_document_file ON document_file
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE employee ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_employee ON employee
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE employee_event ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_event FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_employee_event ON employee_event
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE exit_record ENABLE ROW LEVEL SECURITY;
ALTER TABLE exit_record FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_exit_record ON exit_record
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE expense_claim ENABLE ROW LEVEL SECURITY;
ALTER TABLE expense_claim FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_expense_claim ON expense_claim
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE goal ENABLE ROW LEVEL SECURITY;
ALTER TABLE goal FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_goal ON goal
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE holiday ENABLE ROW LEVEL SECURITY;
ALTER TABLE holiday FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_holiday ON holiday
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE hr_task ENABLE ROW LEVEL SECURITY;
ALTER TABLE hr_task FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_hr_task ON hr_task
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE hr_task_template ENABLE ROW LEVEL SECURITY;
ALTER TABLE hr_task_template FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_hr_task_template ON hr_task_template
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE interview ENABLE ROW LEVEL SECURITY;
ALTER TABLE interview FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_interview ON interview
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE job_opening ENABLE ROW LEVEL SECURITY;
ALTER TABLE job_opening FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_job_opening ON job_opening
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE leave_balance ENABLE ROW LEVEL SECURITY;
ALTER TABLE leave_balance FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_leave_balance ON leave_balance
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE leave_ledger_entry ENABLE ROW LEVEL SECURITY;
ALTER TABLE leave_ledger_entry FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_leave_ledger_entry ON leave_ledger_entry
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE leave_request ENABLE ROW LEVEL SECURITY;
ALTER TABLE leave_request FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_leave_request ON leave_request
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE leave_request_segment ENABLE ROW LEVEL SECURITY;
ALTER TABLE leave_request_segment FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_leave_request_segment ON leave_request_segment
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE leave_type ENABLE ROW LEVEL SECURITY;
ALTER TABLE leave_type FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_leave_type ON leave_type
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE letter_request ENABLE ROW LEVEL SECURITY;
ALTER TABLE letter_request FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_letter_request ON letter_request
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE letter_template ENABLE ROW LEVEL SECURITY;
ALTER TABLE letter_template FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_letter_template ON letter_template
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE notification_preferences ENABLE ROW LEVEL SECURITY;
ALTER TABLE notification_preferences FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_notification_preferences ON notification_preferences
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE notifications ENABLE ROW LEVEL SECURITY;
ALTER TABLE notifications FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_notifications ON notifications
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE office_location ENABLE ROW LEVEL SECURITY;
ALTER TABLE office_location FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_office_location ON office_location
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE payments ENABLE ROW LEVEL SECURITY;
ALTER TABLE payments FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_payments ON payments
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE payroll_investment_proofs ENABLE ROW LEVEL SECURITY;
ALTER TABLE payroll_investment_proofs FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_payroll_investment_proofs ON payroll_investment_proofs
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE payroll_loan_installments ENABLE ROW LEVEL SECURITY;
ALTER TABLE payroll_loan_installments FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_payroll_loan_installments ON payroll_loan_installments
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE payroll_loans ENABLE ROW LEVEL SECURITY;
ALTER TABLE payroll_loans FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_payroll_loans ON payroll_loans
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE payroll_payslips ENABLE ROW LEVEL SECURITY;
ALTER TABLE payroll_payslips FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_payroll_payslips ON payroll_payslips
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE payroll_rules ENABLE ROW LEVEL SECURITY;
ALTER TABLE payroll_rules FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_payroll_rules ON payroll_rules
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE payroll_runs ENABLE ROW LEVEL SECURITY;
ALTER TABLE payroll_runs FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_payroll_runs ON payroll_runs
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE payroll_salary_components ENABLE ROW LEVEL SECURITY;
ALTER TABLE payroll_salary_components FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_payroll_salary_components ON payroll_salary_components
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE payroll_salary_structures ENABLE ROW LEVEL SECURITY;
ALTER TABLE payroll_salary_structures FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_payroll_salary_structures ON payroll_salary_structures
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE payroll_salary_templates ENABLE ROW LEVEL SECURITY;
ALTER TABLE payroll_salary_templates FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_payroll_salary_templates ON payroll_salary_templates
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE payroll_tax_certificates ENABLE ROW LEVEL SECURITY;
ALTER TABLE payroll_tax_certificates FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_payroll_tax_certificates ON payroll_tax_certificates
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE payroll_tax_profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE payroll_tax_profiles FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_payroll_tax_profiles ON payroll_tax_profiles
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE payroll_tds_challans ENABLE ROW LEVEL SECURITY;
ALTER TABLE payroll_tds_challans FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_payroll_tds_challans ON payroll_tds_challans
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE payroll_template_components ENABLE ROW LEVEL SECURITY;
ALTER TABLE payroll_template_components FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_payroll_template_components ON payroll_template_components
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE performance_review ENABLE ROW LEVEL SECURITY;
ALTER TABLE performance_review FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_performance_review ON performance_review
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE poll_options ENABLE ROW LEVEL SECURITY;
ALTER TABLE poll_options FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_poll_options ON poll_options
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE poll_votes ENABLE ROW LEVEL SECURITY;
ALTER TABLE poll_votes FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_poll_votes ON poll_votes
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE polls ENABLE ROW LEVEL SECURITY;
ALTER TABLE polls FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_polls ON polls
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE session ENABLE ROW LEVEL SECURITY;
ALTER TABLE session FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_session ON session
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE shift ENABLE ROW LEVEL SECURITY;
ALTER TABLE shift FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_shift ON shift
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE subscription_snapshots ENABLE ROW LEVEL SECURITY;
ALTER TABLE subscription_snapshots FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_subscription_snapshots ON subscription_snapshots
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE subscriptions ENABLE ROW LEVEL SECURITY;
ALTER TABLE subscriptions FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_subscriptions ON subscriptions
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE team ENABLE ROW LEVEL SECURITY;
ALTER TABLE team FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_team ON team
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE tenant_audit_log ENABLE ROW LEVEL SECURITY;
ALTER TABLE tenant_audit_log FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_tenant_audit_log ON tenant_audit_log
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE tenant_role ENABLE ROW LEVEL SECURITY;
ALTER TABLE tenant_role FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_tenant_role ON tenant_role
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE tenant_statutory_profile ENABLE ROW LEVEL SECURITY;
ALTER TABLE tenant_statutory_profile FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_tenant_statutory_profile ON tenant_statutory_profile
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE tenant_user ENABLE ROW LEVEL SECURITY;
ALTER TABLE tenant_user FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_tenant_user ON tenant_user
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE tickets ENABLE ROW LEVEL SECURITY;
ALTER TABLE tickets FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_tickets ON tickets
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

-- -----------------------------------------------------------------------------
-- 3. Platform + global tables: RLS on (not forced), scope policies
-- -----------------------------------------------------------------------------
ALTER TABLE platform_audit_log ENABLE ROW LEVEL SECURITY;
CREATE POLICY rls_platform_audit_log ON platform_audit_log FOR ALL
    USING (current_setting('app.scope', true) = 'platform')
    WITH CHECK (current_setting('app.scope', true) = 'platform');

ALTER TABLE platform_setting ENABLE ROW LEVEL SECURITY;
CREATE POLICY rls_platform_setting ON platform_setting FOR ALL
    USING (current_setting('app.scope', true) = 'platform')
    WITH CHECK (current_setting('app.scope', true) = 'platform');

ALTER TABLE platform_user ENABLE ROW LEVEL SECURITY;
CREATE POLICY rls_platform_user ON platform_user FOR ALL
    USING (current_setting('app.scope', true) = 'platform')
    WITH CHECK (current_setting('app.scope', true) = 'platform');

ALTER TABLE demo_request ENABLE ROW LEVEL SECURITY;
CREATE POLICY rls_demo_request ON demo_request FOR ALL USING (true) WITH CHECK (true);

ALTER TABLE plans ENABLE ROW LEVEL SECURITY;
CREATE POLICY rls_plans ON plans FOR ALL USING (true) WITH CHECK (true);

ALTER TABLE tenant ENABLE ROW LEVEL SECURITY;
CREATE POLICY rls_tenant ON tenant FOR ALL USING (true) WITH CHECK (true);

-- -----------------------------------------------------------------------------
-- 4. Grants (no TRUNCATE, no DDL, no REFERENCES/TRIGGER for any app role)
-- -----------------------------------------------------------------------------
-- workzenhr_platform: full CRUD everywhere (operator scope, BYPASSRLS).
GRANT SELECT, INSERT, UPDATE, DELETE ON announcement_acks TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON announcements TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON approval_step TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON approval_workflow TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON asset TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON asset_assignment TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON attendance_correction TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON attendance_record TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON candidate TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON department TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON designation TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON document_access_log TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON document_file TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON employee TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON employee_event TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON exit_record TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON expense_claim TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON goal TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON holiday TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON hr_task TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON hr_task_template TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON interview TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON job_opening TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON leave_balance TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON leave_ledger_entry TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON leave_request TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON leave_request_segment TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON leave_type TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON letter_request TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON letter_template TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON notification_preferences TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON notifications TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON office_location TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON payments TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_investment_proofs TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_loan_installments TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_loans TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_payslips TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_rules TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_runs TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_salary_components TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_salary_structures TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_salary_templates TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_tax_certificates TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_tax_profiles TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_tds_challans TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_template_components TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON performance_review TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON poll_options TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON poll_votes TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON polls TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON session TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON shift TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON subscription_snapshots TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON subscriptions TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON team TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON tenant_audit_log TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON tenant_role TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON tenant_statutory_profile TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON tenant_user TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON tickets TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON platform_audit_log TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON platform_setting TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON platform_user TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON demo_request TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON plans TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON tenant TO workzenhr_platform;

-- workzenhr_app: CRUD on tenant tables; read tenant/plans; demo intake.
GRANT SELECT, INSERT, UPDATE, DELETE ON announcement_acks TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON announcements TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON approval_step TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON approval_workflow TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON asset TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON asset_assignment TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON attendance_correction TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON attendance_record TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON candidate TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON department TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON designation TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON document_access_log TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON document_file TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON employee TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON employee_event TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON exit_record TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON expense_claim TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON goal TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON holiday TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON hr_task TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON hr_task_template TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON interview TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON job_opening TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON leave_balance TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON leave_ledger_entry TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON leave_request TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON leave_request_segment TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON leave_type TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON letter_request TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON letter_template TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON notification_preferences TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON notifications TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON office_location TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON payments TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_investment_proofs TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_loan_installments TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_loans TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_payslips TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_rules TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_runs TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_salary_components TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_salary_structures TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_salary_templates TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_tax_certificates TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_tax_profiles TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_tds_challans TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON payroll_template_components TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON performance_review TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON poll_options TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON poll_votes TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON polls TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON session TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON shift TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON subscription_snapshots TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON subscriptions TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON team TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON tenant_audit_log TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON tenant_role TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON tenant_statutory_profile TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON tenant_user TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON tickets TO workzenhr_app;

GRANT SELECT ON tenant, plans TO workzenhr_app;
GRANT SELECT, INSERT ON demo_request TO workzenhr_app;

-- -----------------------------------------------------------------------------
-- 5. Composite (tenant_id, parent) FKs + parent unique indexes
-- -----------------------------------------------------------------------------
CREATE UNIQUE INDEX uq_announcements_tenant_id ON announcements (tenant_id, id);
CREATE UNIQUE INDEX uq_approval_workflow_tenant_id ON approval_workflow (tenant_id, id);
CREATE UNIQUE INDEX uq_attendance_record_tenant_id ON attendance_record (tenant_id, id);
CREATE UNIQUE INDEX uq_department_tenant_id ON department (tenant_id, id);
CREATE UNIQUE INDEX uq_designation_tenant_id ON designation (tenant_id, id);
CREATE UNIQUE INDEX uq_employee_tenant_id ON employee (tenant_id, id);
CREATE UNIQUE INDEX uq_exit_record_tenant_id ON exit_record (tenant_id, id);
CREATE UNIQUE INDEX uq_hr_task_template_tenant_id ON hr_task_template (tenant_id, id);
CREATE UNIQUE INDEX uq_leave_request_tenant_id ON leave_request (tenant_id, id);
CREATE UNIQUE INDEX uq_leave_type_tenant_id ON leave_type (tenant_id, id);
CREATE UNIQUE INDEX uq_office_location_tenant_id ON office_location (tenant_id, id);
CREATE UNIQUE INDEX uq_payroll_loans_tenant_id ON payroll_loans (tenant_id, id);
CREATE UNIQUE INDEX uq_payroll_runs_tenant_id ON payroll_runs (tenant_id, id);
CREATE UNIQUE INDEX uq_payroll_salary_components_tenant_id ON payroll_salary_components (tenant_id, id);
CREATE UNIQUE INDEX uq_payroll_salary_templates_tenant_id ON payroll_salary_templates (tenant_id, id);
CREATE UNIQUE INDEX uq_payroll_tax_profiles_tenant_id ON payroll_tax_profiles (tenant_id, id);
CREATE UNIQUE INDEX uq_poll_options_tenant_id ON poll_options (tenant_id, id);
CREATE UNIQUE INDEX uq_polls_tenant_id ON polls (tenant_id, id);
CREATE UNIQUE INDEX uq_subscriptions_tenant_id ON subscriptions (tenant_id, id);
CREATE UNIQUE INDEX uq_tenant_role_tenant_id ON tenant_role (tenant_id, id);

-- Superseded single-column FKs from V1 (composite versions below).
ALTER TABLE leave_balance DROP CONSTRAINT IF EXISTS fk_leave_balance_leave_type;
ALTER TABLE leave_request DROP CONSTRAINT IF EXISTS fk_leave_request_leave_type;
ALTER TABLE leave_request_segment DROP CONSTRAINT IF EXISTS fk_leave_request_segment_leave_request;

ALTER TABLE leave_request ADD CONSTRAINT fk_leave_request_leave_type_tenant
    FOREIGN KEY (tenant_id, leave_type_id) REFERENCES leave_type (tenant_id, id);
ALTER TABLE leave_balance ADD CONSTRAINT fk_leave_balance_leave_type_tenant
    FOREIGN KEY (tenant_id, leave_type_id) REFERENCES leave_type (tenant_id, id);
ALTER TABLE leave_request_segment ADD CONSTRAINT fk_leave_request_segment_leave_request_tenant
    FOREIGN KEY (tenant_id, leave_request_id) REFERENCES leave_request (tenant_id, id);
ALTER TABLE leave_ledger_entry ADD CONSTRAINT fk_leave_ledger_entry_leave_request_tenant
    FOREIGN KEY (tenant_id, leave_request_id) REFERENCES leave_request (tenant_id, id);
ALTER TABLE leave_ledger_entry ADD CONSTRAINT fk_leave_ledger_entry_leave_type_tenant
    FOREIGN KEY (tenant_id, leave_type_id) REFERENCES leave_type (tenant_id, id);
ALTER TABLE attendance_correction ADD CONSTRAINT fk_attendance_correction_attendance_record_tenant
    FOREIGN KEY (tenant_id, attendance_id) REFERENCES attendance_record (tenant_id, id);
ALTER TABLE asset_assignment ADD CONSTRAINT fk_asset_assignment_employee_tenant
    FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id);
ALTER TABLE employee ADD CONSTRAINT fk_employee_department_tenant
    FOREIGN KEY (tenant_id, department_id) REFERENCES department (tenant_id, id);
ALTER TABLE employee ADD CONSTRAINT fk_employee_designation_tenant
    FOREIGN KEY (tenant_id, designation_id) REFERENCES designation (tenant_id, id);
ALTER TABLE employee ADD CONSTRAINT fk_employee_employee_tenant
    FOREIGN KEY (tenant_id, manager_id) REFERENCES employee (tenant_id, id);
ALTER TABLE employee ADD CONSTRAINT fk_employee_office_location_tenant
    FOREIGN KEY (tenant_id, location_id) REFERENCES office_location (tenant_id, id);
ALTER TABLE designation ADD CONSTRAINT fk_designation_department_tenant
    FOREIGN KEY (tenant_id, department_id) REFERENCES department (tenant_id, id);
ALTER TABLE team ADD CONSTRAINT fk_team_department_tenant
    FOREIGN KEY (tenant_id, department_id) REFERENCES department (tenant_id, id);
ALTER TABLE team ADD CONSTRAINT fk_team_employee_tenant
    FOREIGN KEY (tenant_id, lead_employee_id) REFERENCES employee (tenant_id, id);
ALTER TABLE department ADD CONSTRAINT fk_department_employee_tenant
    FOREIGN KEY (tenant_id, head_employee_id) REFERENCES employee (tenant_id, id);
ALTER TABLE document_file ADD CONSTRAINT fk_document_file_employee_tenant
    FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id);
ALTER TABLE hr_task ADD CONSTRAINT fk_hr_task_employee_tenant
    FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id);
ALTER TABLE hr_task ADD CONSTRAINT fk_hr_task_exit_record_tenant
    FOREIGN KEY (tenant_id, exit_record_id) REFERENCES exit_record (tenant_id, id);
ALTER TABLE hr_task ADD CONSTRAINT fk_hr_task_hr_task_template_tenant
    FOREIGN KEY (tenant_id, template_id) REFERENCES hr_task_template (tenant_id, id);
ALTER TABLE exit_record ADD CONSTRAINT fk_exit_record_employee_tenant
    FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id);
ALTER TABLE employee_event ADD CONSTRAINT fk_employee_event_employee_tenant
    FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id);
ALTER TABLE announcement_acks ADD CONSTRAINT fk_announcement_acks_announcements_tenant
    FOREIGN KEY (tenant_id, announcement_id) REFERENCES announcements (tenant_id, id);
ALTER TABLE poll_options ADD CONSTRAINT fk_poll_options_polls_tenant
    FOREIGN KEY (tenant_id, poll_id) REFERENCES polls (tenant_id, id);
ALTER TABLE poll_votes ADD CONSTRAINT fk_poll_votes_poll_options_tenant
    FOREIGN KEY (tenant_id, option_id) REFERENCES poll_options (tenant_id, id);
ALTER TABLE letter_request ADD CONSTRAINT fk_letter_request_employee_tenant
    FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id);
ALTER TABLE approval_step ADD CONSTRAINT fk_approval_step_approval_workflow_tenant
    FOREIGN KEY (tenant_id, workflow_id) REFERENCES approval_workflow (tenant_id, id);
ALTER TABLE payroll_payslips ADD CONSTRAINT fk_payroll_payslips_payroll_runs_tenant
    FOREIGN KEY (tenant_id, payroll_run_id) REFERENCES payroll_runs (tenant_id, id);
ALTER TABLE payroll_loan_installments ADD CONSTRAINT fk_payroll_loan_installments_payroll_loans_tenant
    FOREIGN KEY (tenant_id, loan_id) REFERENCES payroll_loans (tenant_id, id);
ALTER TABLE payroll_loan_installments ADD CONSTRAINT fk_payroll_loan_installments_payroll_runs_tenant
    FOREIGN KEY (tenant_id, payroll_run_id) REFERENCES payroll_runs (tenant_id, id);
ALTER TABLE payroll_investment_proofs ADD CONSTRAINT fk_payroll_investment_proofs_payroll_tax_profiles_tenant
    FOREIGN KEY (tenant_id, tax_profile_id) REFERENCES payroll_tax_profiles (tenant_id, id);
ALTER TABLE payroll_template_components ADD CONSTRAINT fk_payroll_template_components_payroll_salary_templates_tenant
    FOREIGN KEY (tenant_id, template_id) REFERENCES payroll_salary_templates (tenant_id, id);
ALTER TABLE payroll_template_components ADD CONSTRAINT fk_payroll_template_components_payroll_salary_components_tenant
    FOREIGN KEY (tenant_id, component_id) REFERENCES payroll_salary_components (tenant_id, id);
ALTER TABLE tenant_user ADD CONSTRAINT fk_tenant_user_tenant_role_tenant
    FOREIGN KEY (tenant_id, custom_role_id) REFERENCES tenant_role (tenant_id, id);
ALTER TABLE payments ADD CONSTRAINT fk_payments_subscriptions_tenant
    FOREIGN KEY (tenant_id, subscription_id) REFERENCES subscriptions (tenant_id, id);
ALTER TABLE subscription_snapshots ADD CONSTRAINT fk_subscription_snapshots_subscriptions_tenant
    FOREIGN KEY (tenant_id, subscription_id) REFERENCES subscriptions (tenant_id, id);

-- -----------------------------------------------------------------------------
-- 6. Append-only enforcement for ledger/audit tables
-- -----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION workzenhr_forbid_append_only_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'append-only table % in % forbids %', TG_TABLE_NAME, TG_TABLE_SCHEMA, TG_OP
        USING ERRCODE = '42501';
END;
$$;

CREATE TRIGGER trg_leave_ledger_entry_append_only
    BEFORE UPDATE OR DELETE ON leave_ledger_entry
    FOR EACH ROW EXECUTE FUNCTION workzenhr_forbid_append_only_mutation();

CREATE TRIGGER trg_tenant_audit_log_append_only
    BEFORE UPDATE OR DELETE ON tenant_audit_log
    FOR EACH ROW EXECUTE FUNCTION workzenhr_forbid_append_only_mutation();

CREATE TRIGGER trg_platform_audit_log_append_only
    BEFORE UPDATE OR DELETE ON platform_audit_log
    FOR EACH ROW EXECUTE FUNCTION workzenhr_forbid_append_only_mutation();

CREATE TRIGGER trg_document_access_log_append_only
    BEFORE UPDATE OR DELETE ON document_access_log
    FOR EACH ROW EXECUTE FUNCTION workzenhr_forbid_append_only_mutation();
